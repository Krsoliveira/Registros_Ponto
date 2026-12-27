package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class MigracaoJustificativaDaInclusaoTest extends IntegracaoBase {
    @Autowired private PostgreSQLContainer postgres;
    @Autowired private DataSource fonte;

    private static void inserir(
            JdbcTemplate jdbc, Long funcionario, Long estabelecimento, Long ator, String texto) {
        jdbc.update(
                """
                INSERT INTO tratamento_marcacao
                    (funcionario_id, estabelecimento_id, tipo_marcacao, instante_declarado,
                     fuso_minutos, hora_declarada, justificativa, instante_registro,
                     ator_usuario_id, ator_login)
                VALUES (?, ?, 'ENTRADA', TIMESTAMPTZ '2026-01-01 11:00:00+00', -180,
                        TIMESTAMP '2026-01-01 08:00:00', ?, TIMESTAMPTZ '2026-01-01 12:00:00+00',
                        ?, 'teste')
                """,
                funcionario,
                estabelecimento,
                texto,
                ator);
    }

    @Test
    void papelDaAplicacaoRespeitaOCheck() {
        var usuario = criarUsuario(Perfil.FUNCIONARIO);
        var funcionario = usuario.getFuncionario();
        var jdbc = new JdbcTemplate(fonte);
        inserir(
                jdbc,
                funcionario.getId(),
                funcionario.getEstabelecimento().getId(),
                usuario.getId(),
                " \tabcdefghij\r\n");
        for (String invalida :
                new String[] {
                    "          ", "\t\t\t\t\t\t\t\t\t\t", " \t\r\n \t\r\n \t", "abcdefghi\t\n"
                }) {
            assertThatThrownBy(() ->
                            inserir(
                                    jdbc,
                                    funcionario.getId(),
                                    funcionario.getEstabelecimento().getId(),
                                    usuario.getId(),
                                    invalida))
                    .hasMessageContaining("ck_tratamento_marcacao_justificativa");
        }
    }

    @Test
    void recusaMigracaoComRegistroImutavelIncompativel() throws SQLException {
        String nome = "justificativa_" + UUID.randomUUID().toString().replace("-", "");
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
            migrar(banco, "24");
            Long estabelecimento =
                    jdbc.queryForObject(
                            "INSERT INTO estabelecimentos (nome, documento) VALUES ('Teste', 'AAAAAAAAAAAA00') RETURNING id",
                            Long.class);
            Long funcionario =
                    jdbc.queryForObject(
                            "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo)"
                                    + " VALUES ('T1', 'Pessoa Teste', 'Comercial', 40, TRUE) RETURNING id",
                            Long.class);
            Long ator =
                    jdbc.queryForObject(
                            "INSERT INTO usuarios (login, senha, perfil, ativo, senha_provisoria)"
                                    + " VALUES ('teste', 'teste', 'ADMIN', TRUE, FALSE) RETURNING id",
                            Long.class);
            inserir(jdbc, funcionario, estabelecimento, ator, "\t\t\t\t\t\t\t\t\t\t");
            assertThatThrownBy(() -> migrar(banco, "25"))
                    .hasStackTraceContaining("justificativa(s) incompatível(is)");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT count(*) FROM tratamento_marcacao", Integer.class))
                    .isEqualTo(1);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT count(*) FROM flyway_schema_history WHERE version = '25' AND success",
                                    Integer.class))
                    .isZero();
        } finally {
            try (Connection admin = conectar();
                    Statement comando = admin.createStatement()) {
                comando.execute("DROP DATABASE " + nome);
            }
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
