package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * V16: quem já existe recebe o menor entre o cadastro e a primeira marcação, para nenhum dia com
 * marcação sair do esperado e nenhum saldo histórico mudar. Cada teste cria um banco próprio até a
 * V15, insere funcionários sintéticos e só então roda a V16.
 */
class MigracaoPrimeiroDiaDeTrabalhoTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();
    private static final String HASH = "a".repeat(64);

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName("o primeiro dia dos legados é o menor entre o cadastro e a primeira marcação")
    void legadosRecebemOMenorEntreCadastroEPrimeiraMarcacao() throws SQLException {
        JdbcTemplate banco = bancoAteAV15();
        long estabelecimento = estabelecimento(banco);
        long marcacaoAntesDoCadastro = funcionario(banco, "M1", "2026-03-10");
        marcacao(banco, marcacaoAntesDoCadastro, estabelecimento, 1, "2026-01-05 08:00:00");
        marcacao(banco, marcacaoAntesDoCadastro, estabelecimento, 2, "2026-02-02 08:00:00");
        long cadastroAntesDaMarcacao = funcionario(banco, "M2", "2026-01-10");
        marcacao(banco, cadastroAntesDaMarcacao, estabelecimento, 3, "2026-03-01 08:00:00");
        funcionario(banco, "M3", "2026-02-15");
        funcionario(banco, "M4", null);
        long soMarcacao = funcionario(banco, "M5", null);
        marcacao(banco, soMarcacao, estabelecimento, 4, "2026-04-20 08:00:00");

        aplicarV16(banco);

        List<Map<String, Object>> linhas =
                banco.queryForList(
                        "SELECT matricula, primeiro_dia_de_trabalho::text AS dia FROM funcionarios"
                                + " ORDER BY matricula");
        assertThat(linhas)
                .extracting(l -> l.get("matricula") + "=" + l.get("dia"))
                .containsExactly(
                        "M1=2026-01-05",
                        "M2=2026-01-10",
                        "M3=2026-02-15",
                        "M4=1900-01-01",
                        "M5=2026-04-20");
    }

    @Test
    @DisplayName("a coluna é obrigatória e o padrão é desde sempre")
    void colunaObrigatoriaComPadraoDesdeSempre() throws SQLException {
        JdbcTemplate banco = bancoAteAV15();
        aplicarV16(banco);

        banco.update(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo)"
                        + " VALUES ('N1', 'Pessoa Teste', 'Comercial', 44, TRUE)");

        assertThat(
                        banco.queryForObject(
                                "SELECT primeiro_dia_de_trabalho::text FROM funcionarios"
                                        + " WHERE matricula = 'N1'",
                                String.class))
                .isEqualTo("1900-01-01");
        assertThat(
                        banco.queryForObject(
                                "SELECT is_nullable FROM information_schema.columns WHERE"
                                        + " table_name = 'funcionarios' AND column_name ="
                                        + " 'primeiro_dia_de_trabalho'",
                                String.class))
                .isEqualTo("NO");
    }

    // ── apoio ───────────────────────────────────────────────────

    private JdbcTemplate bancoAteAV15() throws SQLException {
        String nome =
                "primeiro_dia_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
        try (Connection admin = conectar(postgres.getJdbcUrl());
                Statement criar = admin.createStatement()) {
            criar.execute("CREATE DATABASE " + nome);
        }
        JdbcTemplate banco = new JdbcTemplate(fonteDe(urlDoBanco(nome)));
        migrarAte(banco, "15");
        return banco;
    }

    private void aplicarV16(JdbcTemplate banco) {
        migrarAte(banco, "16");
        assertThat(
                        banco.queryForList(
                                "SELECT version FROM flyway_schema_history WHERE success",
                                String.class))
                .contains("16");
    }

    private static void migrarAte(JdbcTemplate banco, String versao) {
        Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .target(versao)
                .load()
                .migrate();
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

    private static long estabelecimento(JdbcTemplate banco) {
        return banco.queryForObject(
                "INSERT INTO estabelecimentos (nome, documento) VALUES ('Filial', '12345678000195')"
                        + " RETURNING id",
                Long.class);
    }

    private static long funcionario(JdbcTemplate banco, String matricula, String cadastro) {
        return banco.queryForObject(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo,"
                        + " data_cadastro) VALUES (?, 'Pessoa Teste', 'Comercial', 44, TRUE,"
                        + " CAST(? AS date)) RETURNING id",
                Long.class,
                matricula,
                cadastro);
    }

    /** Marcação migrada (sem CPF), com a hora local igual ao instante UTC menos 3 horas. */
    private static void marcacao(
            JdbcTemplate banco,
            long funcionarioId,
            long estabelecimentoId,
            long nsr,
            String local) {
        banco.update(
                "INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao, nsr,"
                        + " estabelecimento_id, instante_marcacao, instante_gravacao, fuso_minutos,"
                        + " hash, hash_anterior, versao_hash, origem) VALUES (?,"
                        + " CAST(? AS TIMESTAMP), 'ENTRADA', ?, ?,"
                        + " (CAST(? AS TIMESTAMP) + INTERVAL '3 hours') AT TIME ZONE 'UTC', now(), -180, ?, ?, 1,"
                        + " 'MIGRADA')",
                funcionarioId,
                local,
                nsr,
                estabelecimentoId,
                local,
                HASH,
                HASH);
    }
}
