package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * V21: a carga passa a aceitar decimais sem mudar nenhum valor existente. O segundo teste executa o
 * SQL de volta documentado em docs/deploy.md, seção 9.
 */
class MigracaoCargaDecimalTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName("as cargas existentes não mudam e o banco passa a guardar duas casas")
    void valoresPreservados() throws SQLException {
        JdbcTemplate banco = bancoNaVersao("20");
        long id = funcionarioComCarga(banco, "J1", 44);
        funcionarioComCarga(banco, "J2", 30);

        migrar(banco, "21");

        assertThat(cargas(banco, "funcionarios")).containsExactly("44.00", "30.00");
        assertThat(cargas(banco, "jornada_funcionario")).containsExactly("44.00", "30.00");

        vigencia(banco, id, "42.50", "2030-01-01");
        assertThat(cargas(banco, "jornada_funcionario")).contains("42.50");
        assertThatThrownBy(() -> vigencia(banco, id, "0.99", "2031-01-01"))
                .hasMessageContaining("ck_jornada_funcionario_carga");
        assertThatThrownBy(() -> vigencia(banco, id, "60.01", "2031-01-01"))
                .hasMessageContaining("ck_jornada_funcionario_carga");
    }

    @Test
    @DisplayName("sem carga decimal, o SQL do rollback devolve o schema da V20 e a V21 reaplica")
    void rollbackDocumentado() throws SQLException {
        JdbcTemplate banco = bancoNaVersao("20");
        funcionarioComCarga(banco, "J1", 44);
        migrar(banco, "21");

        banco.execute(
                "ALTER TABLE funcionarios ALTER COLUMN carga_horaria_semanal TYPE INTEGER;"
                        + " ALTER TABLE jornada_funcionario ALTER COLUMN carga_horaria_semanal TYPE INTEGER;"
                        + " DELETE FROM flyway_schema_history WHERE version = '21';");

        assertThat(cargas(banco, "funcionarios")).containsExactly("44");
        assertThat(cargas(banco, "jornada_funcionario")).containsExactly("44");
        migrar(banco, "21");
        assertThat(cargas(banco, "funcionarios")).containsExactly("44.00");
    }

    // ── apoio ───────────────────────────────────────────────────

    private static List<String> cargas(JdbcTemplate banco, String tabela) {
        return banco.queryForList(
                "SELECT carga_horaria_semanal::text FROM " + tabela + " ORDER BY id", String.class);
    }

    private JdbcTemplate bancoNaVersao(String versao) throws SQLException {
        String nome = "carga_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
        try (Connection admin = conectar(postgres.getJdbcUrl());
                Statement criar = admin.createStatement()) {
            criar.execute("CREATE DATABASE " + nome);
        }
        JdbcTemplate banco =
                new JdbcTemplate(
                        new DriverManagerDataSource(
                                urlDoBanco(nome), postgres.getUsername(), postgres.getPassword()));
        migrar(banco, versao);
        return banco;
    }

    private static void migrar(JdbcTemplate banco, String versao) {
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

    /** Funcionário com a vigência inicial, como a V14 deixaria. */
    private static long funcionarioComCarga(JdbcTemplate banco, String matricula, int carga) {
        long id =
                banco.queryForObject(
                        "INSERT INTO funcionarios"
                                + " (matricula, nome, turno, carga_horaria_semanal, ativo)"
                                + " VALUES (?, 'Pessoa Teste', 'Comercial', ?, TRUE) RETURNING id",
                        Long.class,
                        matricula,
                        carga);
        vigencia(banco, id, String.valueOf(carga), "1900-01-01");
        return id;
    }

    private static void vigencia(
            JdbcTemplate banco, long funcionarioId, String carga, String desde) {
        banco.update(
                "INSERT INTO jornada_funcionario"
                        + " (funcionario_id, carga_horaria_semanal, vigente_desde, registrado_por)"
                        + " VALUES (?, CAST(? AS numeric), CAST(? AS date), 'teste')",
                funcionarioId,
                carga,
                desde);
    }
}
