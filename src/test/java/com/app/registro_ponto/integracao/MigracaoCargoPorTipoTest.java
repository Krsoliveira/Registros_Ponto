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
 * V12: o cargo passa a ser só o tipo. Cada teste cria um banco próprio, aplica o schema até a V11,
 * insere cargos com título livre e funcionários vinculados (dados sintéticos) e só então roda a
 * V12.
 */
class MigracaoCargoPorTipoTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA_DE_BANCOS = new AtomicInteger();

    @Autowired private PostgreSQLContainer postgres;

    @Test
    @DisplayName("cargos com título viram um genérico por tipo e ninguém perde o vínculo")
    void cargosComTituloViramGenericos() throws SQLException {
        JdbcTemplate banco = bancoAteAV11();
        long motorista = cargo(banco, "Motorista", "OPERACIONAL");
        long auxiliar = cargo(banco, "Auxiliar", "OPERACIONAL");
        long gerente = cargo(banco, "Gerente de Vendas", "GERENCIA");
        funcionario(banco, "M1", motorista);
        funcionario(banco, "M2", motorista);
        funcionario(banco, "M3", auxiliar);
        funcionario(banco, "M4", gerente);
        funcionario(banco, "M5", null);

        aplicarV12(banco);

        List<Map<String, Object>> cargos =
                banco.queryForList("SELECT grupo, titulo, ativo FROM cargos ORDER BY grupo");
        assertThat(cargos)
                .extracting(c -> c.get("grupo") + "=" + c.get("titulo"))
                .containsExactly(
                        "ADMINISTRATIVO=Administrativo",
                        "GERENCIA=Gerência",
                        "LIDERANCA=Liderança",
                        "OPERACIONAL=Operacional");
        assertThat(cargos).allSatisfy(c -> assertThat(c.get("ativo")).isEqualTo(true));
        assertThat(banco.queryForObject("SELECT count(*) FROM funcionarios", Long.class))
                .isEqualTo(5);
        assertThat(grupoDoCargoDe(banco, "M1")).isEqualTo("OPERACIONAL");
        assertThat(grupoDoCargoDe(banco, "M2")).isEqualTo("OPERACIONAL");
        assertThat(grupoDoCargoDe(banco, "M3")).isEqualTo("OPERACIONAL");
        assertThat(grupoDoCargoDe(banco, "M4")).isEqualTo("GERENCIA");
        assertThat(grupoDoCargoDe(banco, "M5")).isNull();
    }

    @Test
    @DisplayName("o cargo que já era genérico é reaproveitado, com o mesmo id")
    void reaproveitaOGenerico() throws SQLException {
        JdbcTemplate banco = bancoAteAV11();
        long generico = cargo(banco, "Operacional", "OPERACIONAL");
        long antigo = cargo(banco, "Soldador", "OPERACIONAL");
        funcionario(banco, "M1", generico);
        funcionario(banco, "M2", antigo);

        aplicarV12(banco);

        Long idDoOperacional =
                banco.queryForObject(
                        "SELECT id FROM cargos WHERE grupo = 'OPERACIONAL'", Long.class);
        assertThat(idDoOperacional).isEqualTo(generico);
        assertThat(
                        banco.queryForObject(
                                "SELECT count(*) FROM funcionarios WHERE cargo_id = ?",
                                Long.class,
                                generico))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("sem nenhum cargo antes, a migração cria os quatro tipos")
    void tabelaVazia() throws SQLException {
        JdbcTemplate banco = bancoAteAV11();

        aplicarV12(banco);

        assertThat(banco.queryForObject("SELECT count(*) FROM cargos", Long.class)).isEqualTo(4);
    }

    @Test
    @DisplayName("o banco recusa um segundo cargo do mesmo tipo e um título que não é o do tipo")
    void bancoImpoeARegra() throws SQLException {
        JdbcTemplate banco = bancoAteAV11();
        aplicarV12(banco);

        assertThatThrownBy(() ->
                        banco.update(
                                "INSERT INTO cargos (grupo, titulo) VALUES ('OPERACIONAL', 'Operacional')"))
                .hasMessageContaining("uk_cargo_grupo");
        assertThatThrownBy(() ->
                        banco.update(
                                "UPDATE cargos SET titulo = 'Soldador' WHERE grupo = 'OPERACIONAL'"))
                .hasMessageContaining("ck_cargos_titulo_do_tipo");
    }

    // ── apoio ───────────────────────────────────────────────────

    private JdbcTemplate bancoAteAV11() throws SQLException {
        String nome = "cargo_" + SEQUENCIA_DE_BANCOS.incrementAndGet() + "_" + System.nanoTime();
        try (Connection admin = conectar(postgres.getJdbcUrl());
                Statement criar = admin.createStatement()) {
            criar.execute("CREATE DATABASE " + nome);
        }
        JdbcTemplate banco = new JdbcTemplate(fonteDe(urlDoBanco(nome)));
        Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .target("11")
                .load()
                .migrate();
        return banco;
    }

    private void aplicarV12(JdbcTemplate banco) {
        Flyway.configure()
                .dataSource(banco.getDataSource())
                .locations("classpath:db/migration")
                .load()
                .migrate();
        assertThat(
                        banco.queryForList(
                                "SELECT version FROM flyway_schema_history WHERE success",
                                String.class))
                .contains("12");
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

    private static long cargo(JdbcTemplate banco, String titulo, String grupo) {
        return banco.queryForObject(
                "INSERT INTO cargos (titulo, grupo) VALUES (?, ?) RETURNING id",
                Long.class,
                titulo,
                grupo);
    }

    private static void funcionario(JdbcTemplate banco, String matricula, Long cargoId) {
        banco.update(
                "INSERT INTO funcionarios (matricula, nome, turno, carga_horaria_semanal, ativo, cargo_id)"
                        + " VALUES (?, 'Pessoa Teste', 'MANHA', 44, TRUE, ?)",
                matricula,
                cargoId);
    }

    private static String grupoDoCargoDe(JdbcTemplate banco, String matricula) {
        List<String> grupos =
                banco.queryForList(
                        "SELECT c.grupo FROM funcionarios f LEFT JOIN cargos c ON c.id = f.cargo_id"
                                + " WHERE f.matricula = ?",
                        String.class,
                        matricula);
        return grupos.get(0);
    }
}
