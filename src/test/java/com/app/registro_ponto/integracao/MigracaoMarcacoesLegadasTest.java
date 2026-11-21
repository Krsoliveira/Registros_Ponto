package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.dominio.HashMarcacao;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * CA-13: a V4 numera e encadeia as marcações antigas. Cada teste cria um banco próprio dentro do
 * contêiner da suíte, aplica o schema até a V3, insere dados legados sintéticos (sem dado real) e
 * só então roda a V4.
 */
class MigracaoMarcacoesLegadasTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();
    private static final String CPF_A = "52998224725";
    private static final String CPF_B = "11144477735";
    private static final String DOC_1 = "11222333000181";
    private static final String DOC_2 = "45723174000110";

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName(
            "numera por estabelecimento na ordem do tempo, encadeia o hash e não perde nenhuma")
    void numeraEEncadeia() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        long est1 = estabelecimento(banco, DOC_1);
        long est2 = estabelecimento(banco, DOC_2);
        long ana = funcionario(banco, "M1", CPF_A, est1);
        long beto = funcionario(banco, "M2", null, est1);
        long caio = funcionario(banco, "M3", CPF_B, est2);
        // inseridas fora da ordem do tempo; as duas das 08:00 empatam e o id desempata
        long tarde = marcacao(banco, ana, "2025-03-10 17:00:00", "SAIDA_FINAL");
        long cedoDeBeto = marcacao(banco, beto, "2025-03-10 08:00:00", "ENTRADA");
        long cedoDeAna = marcacao(banco, ana, "2025-03-10 08:00:00", "ENTRADA");
        long outroDia = marcacao(banco, ana, "2025-03-09 08:00:00", "ENTRADA");
        long doEst2 = marcacao(banco, caio, "2025-03-10 09:30:15.123456", "ENTRADA");

        aplicarV4(banco);

        assertThat(contar(banco)).isEqualTo(5);
        assertThat(nsrDe(banco, outroDia)).isEqualTo(1);
        assertThat(nsrDe(banco, cedoDeBeto)).isEqualTo(2);
        assertThat(nsrDe(banco, cedoDeAna)).isEqualTo(3);
        assertThat(nsrDe(banco, tarde)).isEqualTo(4);
        assertThat(nsrDe(banco, doEst2)).isEqualTo(1);
        conferirCadeia(banco, est1, DOC_1, List.of(outroDia, cedoDeBeto, cedoDeAna, tarde));
        conferirCadeia(banco, est2, DOC_2, List.of(doEst2));
    }

    @Test
    @DisplayName("preenche origem, CPF só de quem tem, instantes com fuso e preserva a hora local")
    void preencheOsCampos() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        long est = estabelecimento(banco, DOC_1);
        long comCpf = funcionario(banco, "M1", CPF_A, est);
        long semCpf = funcionario(banco, "M2", null, est);
        long a = marcacao(banco, comCpf, "2025-03-10 08:00:00", "ENTRADA");
        long b = marcacao(banco, semCpf, "2025-03-10 08:05:00", "ENTRADA");

        aplicarV4(banco);

        Map<String, Object> linhaA =
                banco.queryForMap("SELECT * FROM registros_ponto WHERE id = ?", a);
        Map<String, Object> linhaB =
                banco.queryForMap("SELECT * FROM registros_ponto WHERE id = ?", b);
        assertThat(linhaA.get("origem")).isEqualTo("MIGRADA");
        assertThat(((Number) linhaA.get("versao_hash")).intValue()).isEqualTo(1);
        assertThat(linhaA.get("cpf")).isEqualTo(CPF_A);
        assertThat(linhaB.get("cpf")).isNull();
        assertThat(((Number) linhaA.get("fuso_minutos")).intValue()).isEqualTo(-180);
        assertThat(instante(banco, a, "instante_marcacao"))
                .isEqualTo(Instant.parse("2025-03-10T11:00:00Z"));
        assertThat(instante(banco, a, "instante_gravacao"))
                .isEqualTo(Instant.parse("2025-03-10T11:00:00Z"));
        assertThat(linhaA.get("hora_marcacao").toString()).startsWith("2025-03-10 08:00:00");
        assertThat(linhaA.get("estabelecimento_id")).isEqualTo(est);
    }

    @Test
    @DisplayName("sem marcações antigas a migração não faz nada")
    void tabelaVazia() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        estabelecimento(banco, DOC_1);

        aplicarV4(banco);

        assertThat(contar(banco)).isZero();
        assertThat(banco.queryForObject("SELECT nsr_atual FROM estabelecimentos", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("recusa, sem alterar nada, se uma marcação for de funcionário sem estabelecimento")
    void recusaSemEstabelecimento() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        long est = estabelecimento(banco, DOC_1);
        long vinculado = funcionario(banco, "M1", CPF_A, est);
        long solto = funcionario(banco, "M2", CPF_B, null);
        marcacao(banco, vinculado, "2025-03-10 08:00:00", "ENTRADA");
        marcacao(banco, solto, "2025-03-10 08:01:00", "ENTRADA");

        assertThatThrownBy(() -> flyway(banco).migrate())
                .isInstanceOf(FlywayException.class)
                .rootCause()
                .hasMessageContaining("sem estabelecimento")
                .hasMessageNotContaining(CPF_A)
                .hasMessageNotContaining(CPF_B);

        assertThat(
                        banco.queryForObject(
                                "SELECT COUNT(*) FROM registros_ponto WHERE nsr IS NOT NULL",
                                Long.class))
                .isZero();
        assertThat(banco.queryForObject("SELECT nsr_atual FROM estabelecimentos", Long.class))
                .isZero();
        assertThat(versoesAplicadas(banco)).doesNotContain("4");
    }

    @Test
    @DisplayName("recusa se o estabelecimento já iniciou a cadeia e ainda tem marcação sem NSR")
    void recusaCadeiaJaIniciada() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        long est = estabelecimento(banco, DOC_1);
        long ana = funcionario(banco, "M1", CPF_A, est);
        marcacao(banco, ana, "2025-03-10 08:00:00", "ENTRADA");
        banco.update("UPDATE estabelecimentos SET nsr_atual = 7");

        assertThatThrownBy(() -> flyway(banco).migrate())
                .isInstanceOf(FlywayException.class)
                .rootCause()
                .hasMessageContaining("já iniciou a cadeia");

        assertThat(
                        banco.queryForObject(
                                "SELECT COUNT(*) FROM registros_ponto WHERE nsr IS NOT NULL",
                                Long.class))
                .isZero();
        assertThat(versoesAplicadas(banco)).doesNotContain("4");
    }

    @Test
    @DisplayName("a verificação independente refaz o hash de cada marcação migrada")
    void migradaConfereComHashMarcacao() throws SQLException {
        JdbcTemplate banco = bancoAteAV3();
        long est = estabelecimento(banco, DOC_1);
        long ana = funcionario(banco, "M1", CPF_A, est);
        for (int i = 0; i < 2500; i++) {
            marcacao(banco, ana, "2025-03-10 08:00:00", "ENTRADA");
        }

        aplicarV4(banco);

        // 2500 > lote de 1000: confirma que a cadeia atravessa os lotes sem lacuna
        List<Map<String, Object>> linhas =
                banco.queryForList(
                        "SELECT nsr, hash, hash_anterior FROM registros_ponto ORDER BY nsr");
        assertThat(linhas).hasSize(2500);
        String anterior = "0".repeat(64);
        for (Map<String, Object> linha : linhas) {
            assertThat(linha.get("hash_anterior")).isEqualTo(anterior);
            anterior = (String) linha.get("hash");
        }
        assertThat(banco.queryForObject("SELECT ultimo_hash FROM estabelecimentos", String.class))
                .isEqualTo(anterior);
        assertThat(banco.queryForObject("SELECT nsr_atual FROM estabelecimentos", Long.class))
                .isEqualTo(2500L);
    }

    // ── apoio ──────────────────────────────────────────────────

    private void conferirCadeia(
            JdbcTemplate banco, long estabelecimentoId, String documento, List<Long> idsNaOrdem) {
        String anterior = HashMarcacao.HASH_INICIAL;
        long nsr = 0;
        for (long id : idsNaOrdem) {
            nsr++;
            Map<String, Object> linha =
                    banco.queryForMap(
                            "SELECT r.nsr, r.cpf, r.tipo_marcacao, r.instante_marcacao, r.instante_gravacao, "
                                    + "r.fuso_minutos, r.hash, r.hash_anterior FROM registros_ponto r WHERE r.id = ?",
                            id);
            Instant marcacao = ((Timestamp) linha.get("instante_marcacao")).toInstant();
            Instant gravacao = ((Timestamp) linha.get("instante_gravacao")).toInstant();
            String esperado =
                    HashMarcacao.calcular(
                            new HashMarcacao.Dados(
                                    nsr,
                                    (String) linha.get("cpf"),
                                    marcacao,
                                    ((Number) linha.get("fuso_minutos")).intValue(),
                                    gravacao,
                                    (String) linha.get("tipo_marcacao"),
                                    documento,
                                    anterior));
            assertThat(linha.get("nsr")).isEqualTo(nsr);
            assertThat(linha.get("hash_anterior")).isEqualTo(anterior);
            assertThat(linha.get("hash")).isEqualTo(esperado);
            anterior = esperado;
        }
        assertThat(
                        banco.queryForObject(
                                "SELECT nsr_atual FROM estabelecimentos WHERE id = ?",
                                Long.class,
                                estabelecimentoId))
                .isEqualTo(nsr);
        assertThat(
                        banco.queryForObject(
                                "SELECT ultimo_hash FROM estabelecimentos WHERE id = ?",
                                String.class,
                                estabelecimentoId))
                .isEqualTo(anterior);
    }

    private JdbcTemplate bancoAteAV3() throws SQLException {
        String nome = "legado_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
        try (Connection admin = conectar(postgres.getJdbcUrl());
                Statement criar = admin.createStatement()) {
            criar.execute("CREATE DATABASE " + nome);
        }
        JdbcTemplate banco = new JdbcTemplate(fonteDe(urlDoBanco(nome)));
        flywayAteAV3(banco).migrate();
        return banco;
    }

    private Flyway flywayAteAV3(JdbcTemplate banco) {
        return Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .target("3")
                .load();
    }

    private Flyway flyway(JdbcTemplate banco) {
        return Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .load();
    }

    private void aplicarV4(JdbcTemplate banco) {
        flyway(banco).migrate();
        assertThat(versoesAplicadas(banco)).contains("4");
    }

    private List<String> versoesAplicadas(JdbcTemplate banco) {
        return banco.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success", String.class);
    }

    private String urlDoBanco(String nome) {
        String url = postgres.getJdbcUrl();
        int barra = url.indexOf('/', "jdbc:postgresql://".length());
        int interrogacao = url.indexOf('?');
        String sufixo = interrogacao >= 0 ? url.substring(interrogacao) : "";
        return url.substring(0, barra + 1) + nome + sufixo;
    }

    private Connection conectar(String url) throws SQLException {
        return DriverManager.getConnection(url, postgres.getUsername(), postgres.getPassword());
    }

    private DriverManagerDataSource fonteDe(String url) {
        return new DriverManagerDataSource(url, postgres.getUsername(), postgres.getPassword());
    }

    private static long estabelecimento(JdbcTemplate banco, String documento) {
        return banco.queryForObject(
                "INSERT INTO estabelecimentos (nome, documento) VALUES ('Filial', ?) RETURNING id",
                Long.class,
                documento);
    }

    private static long funcionario(
            JdbcTemplate banco, String matricula, String cpf, Long estabelecimentoId) {
        return banco.queryForObject(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo, cpf, estabelecimento_id) "
                        + "VALUES (?, 'Pessoa Teste', 'MANHA', 44, TRUE, ?, ?) RETURNING id",
                Long.class,
                matricula,
                cpf,
                estabelecimentoId);
    }

    private static long marcacao(JdbcTemplate banco, long funcionarioId, String hora, String tipo) {
        return banco.queryForObject(
                "INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao) "
                        + "VALUES (?, CAST(? AS TIMESTAMP), ?) RETURNING id",
                Long.class,
                funcionarioId,
                hora,
                tipo);
    }

    private static long contar(JdbcTemplate banco) {
        return banco.queryForObject("SELECT COUNT(*) FROM registros_ponto", Long.class);
    }

    private static long nsrDe(JdbcTemplate banco, long id) {
        return banco.queryForObject("SELECT nsr FROM registros_ponto WHERE id = ?", Long.class, id);
    }

    private static Instant instante(JdbcTemplate banco, long id, String coluna) {
        return banco.queryForObject(
                        "SELECT " + coluna + " FROM registros_ponto WHERE id = ?",
                        OffsetDateTime.class,
                        id)
                .toInstant();
    }
}
