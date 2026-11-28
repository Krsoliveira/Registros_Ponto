package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * V14: cada funcionário recebe a carga atual vigente desde sempre, para nenhum saldo mudar. Cada
 * teste cria um banco próprio até a V13, insere funcionários sintéticos e só então roda a V14.
 */
class MigracaoJornadaComVigenciaTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName("cada funcionário ganha a carga de hoje vigente desde 1900-01-01")
    void cargaAtualViraVigenciaInicial() throws SQLException {
        JdbcTemplate banco = bancoAteAV13();
        funcionario(banco, "J1", 44);
        funcionario(banco, "J2", 30);

        aplicarV14(banco);

        List<Map<String, Object>> vigencias =
                banco.queryForList(
                        "SELECT f.matricula, j.carga_horaria_semanal, j.vigente_desde::text AS desde"
                                + " FROM jornada_funcionario j JOIN funcionarios f"
                                + " ON f.id = j.funcionario_id ORDER BY f.matricula");
        assertThat(vigencias)
                .extracting(v ->
                        v.get("matricula")
                                + "="
                                + v.get("carga_horaria_semanal")
                                + "@"
                                + v.get("desde"))
                .containsExactly("J1=44@1900-01-01", "J2=30@1900-01-01");
    }

    @Test
    @DisplayName("o banco recusa carga fora de 1 a 60 e duas vigências na mesma data")
    void bancoImpoeARegra() throws SQLException {
        JdbcTemplate banco = bancoAteAV13();
        long id = funcionario(banco, "J1", 44);
        aplicarV14(banco);

        assertThatThrownBy(() -> vigencia(banco, id, 0, "2030-01-01"))
                .hasMessageContaining("ck_jornada_funcionario_carga");
        assertThatThrownBy(() -> vigencia(banco, id, 61, "2030-01-01"))
                .hasMessageContaining("ck_jornada_funcionario_carga");
        assertThatThrownBy(() -> vigencia(banco, id, 40, "1900-01-01"))
                .hasMessageContaining("uk_jornada_funcionario_vigencia");
    }

    // ── apoio ───────────────────────────────────────────────────

    private JdbcTemplate bancoAteAV13() throws SQLException {
        String nome = "jornada_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
        try (Connection admin = conectar(postgres.getJdbcUrl());
                Statement criar = admin.createStatement()) {
            criar.execute("CREATE DATABASE " + nome);
        }
        JdbcTemplate banco = new JdbcTemplate(fonteDe(urlDoBanco(nome)));
        Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .target("13")
                .load()
                .migrate();
        return banco;
    }

    private void aplicarV14(JdbcTemplate banco) {
        Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .target("14")
                .load()
                .migrate();
        assertThat(
                        banco.queryForList(
                                "SELECT version FROM flyway_schema_history WHERE success",
                                String.class))
                .contains("14");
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

    private static long funcionario(JdbcTemplate banco, String matricula, int carga) {
        return banco.queryForObject(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo)"
                        + " VALUES (?, 'Pessoa Teste', 'Comercial', ?, TRUE) RETURNING id",
                Long.class,
                matricula,
                carga);
    }

    private static void vigencia(JdbcTemplate banco, long funcionarioId, int carga, String desde) {
        banco.update(
                "INSERT INTO jornada_funcionario"
                        + " (funcionario_id, carga_horaria_semanal, vigente_desde, registrado_por)"
                        + " VALUES (?, ?, CAST(? AS date), 'teste')",
                funcionarioId,
                carga,
                desde);
    }
}
