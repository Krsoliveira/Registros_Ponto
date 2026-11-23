package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * CA-06: o banco recusa alterar ou apagar marcação. Duas camadas, cada uma provada sozinha: o papel
 * da aplicação não tem a permissão, e o gatilho recusa até o dono.
 */
class ImutabilidadeNoBancoTest extends IntegracaoBase {

    private static final String SEM_PERMISSAO = "permission denied";
    private static final String GATILHO = "imutavel";
    private static final String UPDATE_DA_MARCACAO =
            "UPDATE registros_ponto SET tipo_marcacao = 'SAIDA_FINAL' WHERE estabelecimento_id = ?";
    private static final String DELETE_DA_MARCACAO =
            "DELETE FROM registros_ponto WHERE estabelecimento_id = ?";
    private static final String TRUNCATE = "TRUNCATE TABLE registros_ponto CASCADE";

    @Autowired private DataSource dataSource;
    @Autowired private ConexaoDoDono dono;

    private JdbcTemplate comoAplicacao() {
        return new JdbcTemplate(dataSource);
    }

    private Estabelecimento comUmaMarcacao() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        int status = baterPonto(entrar(u), "ENTRADA").andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(200);
        return est;
    }

    private long marcacoesDe(Estabelecimento est) {
        return comoAplicacao()
                .queryForObject(
                        "SELECT COUNT(*) FROM registros_ponto WHERE estabelecimento_id = ?",
                        Long.class,
                        est.getId());
    }

    private String tipoDaMarcacao(Estabelecimento est) {
        return comoAplicacao()
                .queryForObject(
                        "SELECT tipo_marcacao FROM registros_ponto WHERE estabelecimento_id = ?",
                        String.class,
                        est.getId());
    }

    // ── papel da aplicação ──────────────────────────────────────

    @Test
    @DisplayName("o papel da aplicação não tem UPDATE, DELETE nem TRUNCATE nas marcações")
    void aplicacaoSemPermissao() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() -> comoAplicacao().update(UPDATE_DA_MARCACAO, est.getId()))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().update(DELETE_DA_MARCACAO, est.getId()))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().execute(TRUNCATE))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);

        assertThat(marcacoesDe(est)).isEqualTo(1);
        assertThat(tipoDaMarcacao(est)).isEqualTo("ENTRADA");
    }

    @Test
    @DisplayName("a aplicação continua inserindo e lendo marcações e gravando as outras tabelas")
    void aplicacaoInsereELe() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThat(
                        comoAplicacao()
                                .update(
                                        "UPDATE estabelecimentos SET endereco = 'Rua Nova, 1' WHERE id = ?",
                                        est.getId()))
                .isEqualTo(1);
        assertThat(marcacoesDe(est)).isEqualTo(1);
    }

    // ── tratamento de marcação (inclusão): mesma garantia ───────

    private static final String ALTERAR_INCLUSAO =
            "UPDATE tratamento_marcacao SET justificativa = 'outra justificativa qualquer' WHERE id = ?";
    private static final String APAGAR_INCLUSAO = "DELETE FROM tratamento_marcacao WHERE id = ?";

    private Long umaInclusao() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        return comoAplicacao()
                .queryForObject(
                        "INSERT INTO tratamento_marcacao (funcionario_id, estabelecimento_id,"
                                + " tipo_marcacao, instante_declarado, fuso_minutos, hora_declarada,"
                                + " justificativa, instante_registro, ator_usuario_id, ator_login)"
                                + " SELECT ?, ?, 'ENTRADA', t.i, -180,"
                                + " (t.i AT TIME ZONE 'UTC') - interval '180 minutes',"
                                + " 'Esqueci de bater a entrada', now(), ?, ?"
                                + " FROM (SELECT date_trunc('microseconds', now() - interval '1 day') AS i) t"
                                + " RETURNING id",
                        Long.class,
                        u.getFuncionario().getId(),
                        est.getId(),
                        u.getId(),
                        u.getLogin());
    }

    @Test
    @DisplayName("a aplicação e até o dono não alteram nem apagam uma inclusão")
    void inclusaoImutavel() throws Exception {
        Long id = umaInclusao();

        assertThatThrownBy(() -> comoAplicacao().update(ALTERAR_INCLUSAO, id))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().update(APAGAR_INCLUSAO, id))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> dono.jdbc().update(ALTERAR_INCLUSAO, id))
                .hasMessageContaining(GATILHO);
        assertThatThrownBy(() -> dono.jdbc().update(APAGAR_INCLUSAO, id))
                .hasMessageContaining(GATILHO);
        assertThatThrownBy(() -> dono.jdbc().execute("TRUNCATE TABLE tratamento_marcacao CASCADE"))
                .hasMessageContaining(GATILHO);

        assertThat(
                        comoAplicacao()
                                .queryForObject(
                                        "SELECT justificativa FROM tratamento_marcacao WHERE id = ?",
                                        String.class,
                                        id))
                .isEqualTo("Esqueci de bater a entrada");
    }

    // ── gatilho, mesmo para o dono ──────────────────────────────

    @Test
    @DisplayName("o gatilho recusa UPDATE do dono e a linha não muda")
    void donoNaoAltera() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() -> dono.jdbc().update(UPDATE_DA_MARCACAO, est.getId()))
                .hasMessageContaining(GATILHO);

        assertThat(tipoDaMarcacao(est)).isEqualTo("ENTRADA");
    }

    @Test
    @DisplayName("o gatilho recusa DELETE do dono e a linha continua lá")
    void donoNaoApaga() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() -> dono.jdbc().update(DELETE_DA_MARCACAO, est.getId()))
                .hasMessageContaining(GATILHO);

        assertThat(marcacoesDe(est)).isEqualTo(1);
    }

    @Test
    @DisplayName("o gatilho recusa TRUNCATE do dono")
    void donoNaoTrunca() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() -> dono.jdbc().execute(TRUNCATE)).hasMessageContaining(GATILHO);

        assertThat(marcacoesDe(est)).isEqualTo(1);
    }
}
