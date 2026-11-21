package db.migration;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;

/**
 * V4 da T4b: dá NSR, hash encadeado, instantes com fuso e {@code origem = MIGRADA} às marcações
 * anteriores à T4 (RN-11, CA-13). Em uma só transação do Flyway: ou todas migram, ou nenhuma.
 *
 * <p>Ordem: por estabelecimento do funcionário, por {@code hora_marcacao} e depois {@code id}. O
 * NSR recomeça em 1 em cada estabelecimento. Marcação antiga não guarda o instante de gravação; o
 * da migração repete o da marcação, o que satisfaz "gravação não anterior à marcação" (CA-03).
 *
 * <p>Recusa, sem alterar nada, quando há marcação de funcionário sem estabelecimento (não há como
 * numerá-la) ou quando um estabelecimento com marcações antigas já iniciou a cadeia (os NSR novos
 * ficariam antes dos antigos). As mensagens trazem só contagens e ids, nunca nome nem CPF.
 *
 * <p>A fórmula do hash é uma cópia congelada da v1 ({@code HashMarcacao}): uma migração já aplicada
 * não pode mudar de resultado se o código da aplicação evoluir. O teste {@code
 * MigracaoMarcacoesLegadasTest} garante que as duas continuam iguais.
 */
public class MigracaoMarcacoesLegadas implements JavaMigration {

    private static final String VERSAO_DA_MIGRACAO = "4";
    private static final int VERSAO_DO_HASH = 1;
    private static final String HASH_INICIAL = "0".repeat(64);
    private static final int TAMANHO_DO_LOTE = 1000;
    private static final int SEGUNDOS_POR_MINUTO = 60;
    private static final DateTimeFormatter FORMATO_DO_INSTANTE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

    private static final String SQL_SEM_ESTABELECIMENTO =
            "SELECT COUNT(*) FROM registros_ponto r JOIN funcionarios f ON f.id = r.funcionario_id "
                    + "WHERE r.nsr IS NULL AND f.estabelecimento_id IS NULL";
    private static final String SQL_ESTABELECIMENTOS_COM_LEGADO =
            "SELECT DISTINCT f.estabelecimento_id FROM registros_ponto r "
                    + "JOIN funcionarios f ON f.id = r.funcionario_id "
                    + "WHERE r.nsr IS NULL AND f.estabelecimento_id IS NOT NULL "
                    + "ORDER BY f.estabelecimento_id";
    private static final String SQL_BLOQUEAR_ESTABELECIMENTO =
            "SELECT documento, fuso, nsr_atual FROM estabelecimentos WHERE id = ? FOR UPDATE";
    private static final String SQL_MARCACOES_LEGADAS =
            "SELECT r.id, r.hora_marcacao, r.tipo_marcacao, f.cpf FROM registros_ponto r "
                    + "JOIN funcionarios f ON f.id = r.funcionario_id "
                    + "WHERE f.estabelecimento_id = ? AND r.nsr IS NULL "
                    + "ORDER BY r.hora_marcacao, r.id";
    private static final String SQL_ATUALIZAR_MARCACAO =
            "UPDATE registros_ponto SET nsr = ?, estabelecimento_id = ?, cpf = ?, "
                    + "instante_marcacao = ?, instante_gravacao = ?, fuso_minutos = ?, hash = ?, "
                    + "hash_anterior = ?, versao_hash = "
                    + VERSAO_DO_HASH
                    + ", origem = 'MIGRADA' WHERE id = ?";
    private static final String SQL_AVANCAR_CADEIA =
            "UPDATE estabelecimentos SET nsr_atual = ?, ultimo_hash = ? WHERE id = ?";

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion(VERSAO_DA_MIGRACAO);
    }

    @Override
    public String getDescription() {
        return "migrar marcacoes legadas";
    }

    /** Sem checksum: o Flyway não detecta edição desta classe; por isso ela não se edita. */
    @Override
    public Integer getChecksum() {
        return null;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context contexto) throws SQLException {
        Connection conexao = contexto.getConnection();
        exigirTodasComEstabelecimento(conexao);
        for (long estabelecimentoId : estabelecimentosComLegado(conexao)) {
            migrarEstabelecimento(conexao, estabelecimentoId);
        }
    }

    private static void exigirTodasComEstabelecimento(Connection conexao) throws SQLException {
        long semEstabelecimento = contar(conexao, SQL_SEM_ESTABELECIMENTO);
        if (semEstabelecimento > 0) {
            throw new IllegalStateException(
                    "Migração V4 recusada: "
                            + semEstabelecimento
                            + " marcação(ões) de funcionários sem estabelecimento. Vincule os"
                            + " funcionários a um estabelecimento e suba a aplicação de novo.");
        }
    }

    private static long contar(Connection conexao, String sql) throws SQLException {
        try (Statement consulta = conexao.createStatement();
                ResultSet resultado = consulta.executeQuery(sql)) {
            resultado.next();
            return resultado.getLong(1);
        }
    }

    private static List<Long> estabelecimentosComLegado(Connection conexao) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (Statement consulta = conexao.createStatement();
                ResultSet resultado = consulta.executeQuery(SQL_ESTABELECIMENTOS_COM_LEGADO)) {
            while (resultado.next()) {
                ids.add(resultado.getLong(1));
            }
        }
        return ids;
    }

    private static void migrarEstabelecimento(Connection conexao, long estabelecimentoId)
            throws SQLException {
        String documento;
        ZoneId zona;
        try (PreparedStatement consulta = conexao.prepareStatement(SQL_BLOQUEAR_ESTABELECIMENTO)) {
            consulta.setLong(1, estabelecimentoId);
            try (ResultSet resultado = consulta.executeQuery()) {
                resultado.next();
                if (resultado.getLong("nsr_atual") > 0) {
                    throw new IllegalStateException(
                            "Migração V4 recusada: o estabelecimento "
                                    + estabelecimentoId
                                    + " já iniciou a cadeia e ainda tem marcações sem NSR.");
                }
                documento = resultado.getString("documento");
                zona = ZoneId.of(resultado.getString("fuso"));
            }
        }
        encadear(conexao, estabelecimentoId, documento, zona);
    }

    private static void encadear(
            Connection conexao, long estabelecimentoId, String documento, ZoneId zona)
            throws SQLException {
        long nsr = 0;
        String hashAnterior = HASH_INICIAL;
        int pendentesNoLote = 0;
        try (PreparedStatement leitura = conexao.prepareStatement(SQL_MARCACOES_LEGADAS);
                PreparedStatement escrita = conexao.prepareStatement(SQL_ATUALIZAR_MARCACAO)) {
            leitura.setFetchSize(TAMANHO_DO_LOTE);
            leitura.setLong(1, estabelecimentoId);
            try (ResultSet marcacoes = leitura.executeQuery()) {
                while (marcacoes.next()) {
                    nsr++;
                    hashAnterior =
                            gravarMarcacao(
                                    escrita,
                                    marcacoes,
                                    estabelecimentoId,
                                    documento,
                                    zona,
                                    nsr,
                                    hashAnterior);
                    pendentesNoLote++;
                    if (pendentesNoLote == TAMANHO_DO_LOTE) {
                        escrita.executeBatch();
                        pendentesNoLote = 0;
                    }
                }
            }
            escrita.executeBatch();
        }
        avancarCadeia(conexao, estabelecimentoId, nsr, hashAnterior);
    }

    /** Preenche uma marcação e devolve o hash dela, que é o "anterior" da próxima. */
    private static String gravarMarcacao(
            PreparedStatement escrita,
            ResultSet marcacao,
            long estabelecimentoId,
            String documento,
            ZoneId zona,
            long nsr,
            String hashAnterior)
            throws SQLException {
        long id = marcacao.getLong("id");
        String tipo = marcacao.getString("tipo_marcacao");
        String cpf = marcacao.getString("cpf");
        LocalDateTime horaLocal = marcacao.getObject("hora_marcacao", LocalDateTime.class);
        ZonedDateTime marcacaoNaZona = ZonedDateTime.ofLocal(horaLocal, zona, null);
        Instant instante = marcacaoNaZona.toInstant();
        int fusoMinutos = marcacaoNaZona.getOffset().getTotalSeconds() / SEGUNDOS_POR_MINUTO;
        String hash =
                hashV1(nsr, cpf, instante, fusoMinutos, instante, tipo, documento, hashAnterior);

        OffsetDateTime instanteUtc = instante.atOffset(ZoneOffset.UTC);
        escrita.setLong(1, nsr);
        escrita.setLong(2, estabelecimentoId);
        if (cpf == null) {
            escrita.setNull(3, Types.VARCHAR);
        } else {
            escrita.setString(3, cpf);
        }
        escrita.setObject(4, instanteUtc);
        escrita.setObject(5, instanteUtc);
        escrita.setInt(6, fusoMinutos);
        escrita.setString(7, hash);
        escrita.setString(8, hashAnterior);
        escrita.setLong(9, id);
        escrita.addBatch();
        return hash;
    }

    private static void avancarCadeia(
            Connection conexao, long estabelecimentoId, long nsr, String ultimoHash)
            throws SQLException {
        try (PreparedStatement atualizacao = conexao.prepareStatement(SQL_AVANCAR_CADEIA)) {
            atualizacao.setLong(1, nsr);
            atualizacao.setString(2, ultimoHash);
            atualizacao.setLong(3, estabelecimentoId);
            atualizacao.executeUpdate();
        }
    }

    /**
     * Cópia congelada do hash v1: {@code v1|nsr|cpf|marcação UTC|fuso|gravação UTC|tipo|documento|
     * anterior}, em UTF-8, com os instantes truncados para microssegundos. Não editar: qualquer
     * mudança de fórmula é uma versão nova de hash, nunca uma alteração desta.
     */
    static String hashV1(
            long nsr,
            String cpf,
            Instant instanteMarcacao,
            int fusoMinutos,
            Instant instanteGravacao,
            String tipo,
            String documento,
            String hashAnterior) {
        String serializado =
                String.join(
                        "|",
                        "v" + VERSAO_DO_HASH,
                        Long.toString(nsr),
                        cpf == null ? "" : cpf,
                        formatar(instanteMarcacao),
                        Integer.toString(fusoMinutos),
                        formatar(instanteGravacao),
                        tipo,
                        documento,
                        hashAnterior);
        try {
            byte[] resumo =
                    MessageDigest.getInstance("SHA-256")
                            .digest(serializado.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(resumo);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível na JVM.", e);
        }
    }

    private static String formatar(Instant instante) {
        return FORMATO_DO_INSTANTE.format(
                instante.truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    }
}
