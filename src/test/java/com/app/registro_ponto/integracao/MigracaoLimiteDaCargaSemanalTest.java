package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A V24 valida os cadastros existentes e protege novas escritas sem alterar valores. */
class MigracaoLimiteDaCargaSemanalTest extends IntegracaoBase {
    @Autowired private PostgreSQLContainer postgres;
    @Autowired private DataSource fonte;

    @Test
    void migraSomenteDadosValidos() throws SQLException {
        String nome = "limite_carga_" + System.nanoTime();
        try (Connection admin = conectar();
                Statement comando = admin.createStatement()) {
            comando.execute("CREATE DATABASE " + nome);
        }
        try {
            String url = postgres.getJdbcUrl();
            int barra = url.indexOf('/', "jdbc:postgresql://".length());
            int interrogacao = url.indexOf('?');
            String sufixo = interrogacao < 0 ? "" : url.substring(interrogacao);
            DataSource banco =
                    new DriverManagerDataSource(
                            url.substring(0, barra + 1) + nome + sufixo,
                            postgres.getUsername(),
                            postgres.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(banco);
            migrar(banco, "23");
            jdbc.update(
                    "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo)"
                            + " VALUES ('T1', 'Pessoa Teste', 'Comercial', 36.5, TRUE),"
                            + " ('T2', 'Pessoa Teste', 'Comercial', 80, TRUE)");

            assertThatThrownBy(() -> migrar(banco, "24"))
                    .hasStackTraceContaining("Carga semanal fora da faixa de 1 a 60 horas");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT carga_horaria_semanal FROM funcionarios WHERE matricula = 'T2'",
                                    java.math.BigDecimal.class))
                    .isEqualByComparingTo("80");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT count(*) FROM pg_constraint WHERE conname = 'ck_funcionarios_carga_semanal'",
                                    Integer.class))
                    .isZero();

            // Corrige apenas o dado sintético deste banco isolado para testar a segunda execução.
            jdbc.update(
                    "UPDATE funcionarios SET carga_horaria_semanal = 60 WHERE matricula = 'T2'");
            migrar(banco, "24");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT carga_horaria_semanal FROM funcionarios WHERE matricula = 'T1'",
                                    java.math.BigDecimal.class))
                    .isEqualByComparingTo("36.5");
            conferirLimites(jdbc, "T1");
        } finally {
            try (Connection admin = conectar();
                    Statement comando = admin.createStatement()) {
                comando.execute("DROP DATABASE " + nome);
            }
        }
    }

    @Test
    void papelDaAplicacaoTambemRespeitaLimites() {
        var funcionario =
                criarUsuario(com.app.registro_ponto.modelo.Usuario.Perfil.FUNCIONARIO)
                        .getFuncionario();
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        for (String carga : new String[] {"1", "36.5", "60"}) {
            assertThat(
                            jdbc.update(
                                    "UPDATE funcionarios SET carga_horaria_semanal = ? WHERE id = ?",
                                    new java.math.BigDecimal(carga),
                                    funcionario.getId()))
                    .isEqualTo(1);
        }
        for (String carga : new String[] {"0", "0.99", "60.01", "80"}) {
            assertThatThrownBy(() ->
                            jdbc.update(
                                    "UPDATE funcionarios SET carga_horaria_semanal = ? WHERE id = ?",
                                    new java.math.BigDecimal(carga),
                                    funcionario.getId()))
                    .hasMessageContaining("ck_funcionarios_carga_semanal");
        }
    }

    private static void conferirLimites(JdbcTemplate jdbc, String matricula) {
        for (String carga : new String[] {"1", "36.5", "60"}) {
            assertThat(
                            jdbc.update(
                                    "UPDATE funcionarios SET carga_horaria_semanal = ? WHERE matricula = ?",
                                    new java.math.BigDecimal(carga),
                                    matricula))
                    .isEqualTo(1);
        }
        for (String carga : new String[] {"0", "0.99", "60.01", "80"}) {
            assertThatThrownBy(() ->
                            jdbc.update(
                                    "UPDATE funcionarios SET carga_horaria_semanal = ? WHERE matricula = ?",
                                    new java.math.BigDecimal(carga),
                                    matricula))
                    .hasMessageContaining("ck_funcionarios_carga_semanal");
        }
    }

    private static void migrar(DataSource banco, String versao) {
        Flyway.configure()
                .dataSource(banco)
                .locations("classpath:db/migration")
                .target(versao)
                .load()
                .migrate();
    }

    private Connection conectar() throws SQLException {
        return DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }
}
