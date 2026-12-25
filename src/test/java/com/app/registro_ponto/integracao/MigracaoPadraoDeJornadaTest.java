package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V22: o padrão em ciclo é opcional e a migração não converte ninguém. */
class MigracaoPadraoDeJornadaTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName("CA-01: as vigências existentes ficam sem padrão e com a mesma carga")
    void ninguemEConvertido() throws SQLException {
        JdbcTemplate banco = bancoNaVersao("21");
        banco.update(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo)"
                        + " VALUES ('P1', 'Pessoa Teste', 'Comercial', 42.5, TRUE)");
        banco.update(
                "INSERT INTO jornada_funcionario (funcionario_id, carga_horaria_semanal,"
                        + " vigente_desde, registrado_por)"
                        + " SELECT id, 42.5, DATE '1900-01-01', 'teste' FROM funcionarios");

        migrar(banco, "22");

        assertThat(
                        banco.queryForObject(
                                "SELECT count(*) FROM jornada_funcionario"
                                        + " WHERE carga_horaria_semanal = 42.5"
                                        + " AND minutos_por_dia IS NULL"
                                        + " AND referencia_do_ciclo IS NULL"
                                        + " AND feriado_abate IS NULL",
                                Integer.class))
                .isEqualTo(1);
    }

    private JdbcTemplate bancoNaVersao(String versao) throws SQLException {
        String nome = "padrao_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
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
}
