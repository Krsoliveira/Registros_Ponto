package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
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
 * A tabela das desconsiderações é só de inserção, aponta para exatamente uma marcação (original ou
 * inclusão), no máximo uma vez, e guarda um motivo de verdade. O banco impõe tudo isso, não só a
 * aplicação.
 */
class DesconsideracaoNoBancoTest extends IntegracaoBase {

    private static final String SEM_PERMISSAO = "permission denied";
    private static final String GATILHO = "imutavel";
    private static final String MOTIVO = "Marcou o tipo errado por engano";

    @Autowired private DataSource fonte;
    @Autowired private ConexaoDoDono dono;

    private JdbcTemplate comoAplicacao() {
        return new JdbcTemplate(fonte);
    }

    private record Cenario(Usuario funcionario, Usuario autor, long registroId) {}

    private Cenario cenario() {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        long registro =
                comoAplicacao()
                        .queryForObject(
                                "SELECT id FROM registros_ponto WHERE funcionario_id = ?",
                                Long.class,
                                u.getFuncionario().getId());
        return new Cenario(u, criarUsuario(Perfil.ADMIN), registro);
    }

    private int inserirDoRegistro(Cenario c, long registroId, String motivo) {
        return comoAplicacao()
                .update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, registro_ponto_id, motivo,"
                                + " instante_registro, ator_usuario_id, ator_login)"
                                + " VALUES (gen_random_uuid(), ?, ?, ?, now(), ?, ?)",
                        c.funcionario().getFuncionario().getId(),
                        registroId,
                        motivo,
                        c.autor().getId(),
                        c.autor().getLogin());
    }

    // ── o que a tabela aceita e recusa ──────────────────────────────────

    @Test
    @DisplayName("aceita uma desconsideração com motivo e recusa a segunda do mesmo alvo")
    void umaPorAlvo() {
        Cenario c = cenario();

        assertThat(inserirDoRegistro(c, c.registroId(), MOTIVO)).isEqualTo(1);

        assertThatThrownBy(() -> inserirDoRegistro(c, c.registroId(), MOTIVO))
                .rootCause()
                .hasMessageContaining("uq_desconsideracao_registro");
    }

    @Test
    @DisplayName("recusa motivo curto demais, só com espaços")
    void motivoDeVerdade() {
        Cenario c = cenario();

        assertThatThrownBy(() -> inserirDoRegistro(c, c.registroId(), "curto"))
                .rootCause()
                .hasMessageContaining("ck_desconsideracao_motivo");
        assertThatThrownBy(() -> inserirDoRegistro(c, c.registroId(), "\n\n\n\n\n\t\t\r\r\n\n"))
                .rootCause()
                .hasMessageContaining("ck_desconsideracao_motivo");
        assertThatThrownBy(() -> inserirDoRegistro(c, c.registroId(), "          "))
                .rootCause()
                .hasMessageContaining("ck_desconsideracao_motivo");
    }

    @Test
    @DisplayName("exige exatamente um alvo: nem nenhum, nem os dois")
    void umAlvoSo() {
        Cenario c = cenario();
        Long funcionarioId = c.funcionario().getFuncionario().getId();
        String insercao =
                "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, registro_ponto_id,"
                        + " tratamento_id, motivo, instante_registro, ator_usuario_id, ator_login)"
                        + " VALUES (gen_random_uuid(), ?, ?, ?, ?, now(), ?, ?)";

        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        insercao,
                                        funcionarioId,
                                        null,
                                        null,
                                        MOTIVO,
                                        c.autor().getId(),
                                        c.autor().getLogin()))
                .rootCause()
                .hasMessageContaining("ck_desconsideracao_um_alvo");
        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        insercao,
                                        funcionarioId,
                                        c.registroId(),
                                        1L,
                                        MOTIVO,
                                        c.autor().getId(),
                                        c.autor().getLogin()))
                .rootCause()
                .hasMessageContaining("ck_desconsideracao_um_alvo");
    }

    @Test
    @DisplayName("o alvo precisa existir (chave estrangeira)")
    void alvoExistente() {
        Cenario c = cenario();

        assertThatThrownBy(() -> inserirDoRegistro(c, Long.MAX_VALUE, MOTIVO))
                .rootCause()
                .hasMessageContaining("fk_desconsideracao_registro");
    }

    @Test
    @DisplayName("uma inclusão também só é desconsiderada uma vez")
    void umaPorInclusao() {
        Cenario c = cenario();
        Long funcionarioId = c.funcionario().getFuncionario().getId();
        Long estabelecimentoId =
                comoAplicacao()
                        .queryForObject(
                                "SELECT estabelecimento_id FROM registros_ponto WHERE id = ?",
                                Long.class,
                                c.registroId());
        Long inclusaoId =
                comoAplicacao()
                        .queryForObject(
                                "INSERT INTO tratamento_marcacao (funcionario_id, estabelecimento_id,"
                                        + " tipo_marcacao, instante_declarado, fuso_minutos, hora_declarada,"
                                        + " justificativa, instante_registro, ator_usuario_id, ator_login)"
                                        + " VALUES (?, ?, 'SAIDA_FINAL', now() - interval '1 day', -180,"
                                        + " (now() - interval '1 day') AT TIME ZONE 'America/Sao_Paulo',"
                                        + " ?, now(), ?, ?) RETURNING id",
                                Long.class,
                                funcionarioId,
                                estabelecimentoId,
                                MOTIVO,
                                c.autor().getId(),
                                c.autor().getLogin());
        String insercao =
                "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, tratamento_id, motivo,"
                        + " instante_registro, ator_usuario_id, ator_login)"
                        + " VALUES (gen_random_uuid(), ?, ?, ?, now(), ?, ?)";
        Object[] valores = {
            funcionarioId, inclusaoId, MOTIVO, c.autor().getId(), c.autor().getLogin()
        };

        Long outra = cenario().funcionario().getFuncionario().getId();
        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        insercao,
                                        outra,
                                        inclusaoId,
                                        MOTIVO,
                                        c.autor().getId(),
                                        c.autor().getLogin()))
                .rootCause()
                .hasMessageContaining("fk_desconsideracao_tratamento");

        assertThat(comoAplicacao().update(insercao, valores)).isEqualTo(1);
        assertThatThrownBy(() -> comoAplicacao().update(insercao, valores))
                .rootCause()
                .hasMessageContaining("uq_desconsideracao_tratamento");
    }

    @Test
    @DisplayName("o banco recusa dar TRATAR_MARCACAO ao perfil funcionário")
    void funcionarioNuncaNoBanco() {
        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        "UPDATE permissoes_perfil SET permitido = true"
                                                + " WHERE recurso = 'TRATAR_MARCACAO'"
                                                + " AND perfil = 'FUNCIONARIO'"))
                .rootCause()
                .hasMessageContaining("ck_permissoes_tratar_marcacao");
    }

    @Test
    @DisplayName("recusa a marcação de uma pessoa gravada em nome de outra")
    void marcacaoDeOutraPessoa() {
        Cenario dona = cenario();
        Cenario outra = cenario();
        Cenario trocado = new Cenario(outra.funcionario(), dona.autor(), dona.registroId());

        assertThatThrownBy(() -> inserirDoRegistro(trocado, dona.registroId(), MOTIVO))
                .rootCause()
                .hasMessageContaining("fk_desconsideracao_registro");
    }

    @Test
    @DisplayName("toda desconsideração pertence a um pedido")
    void pedidoObrigatorio() {
        Cenario c = cenario();

        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        "INSERT INTO desconsideracao_marcacao (funcionario_id,"
                                                + " registro_ponto_id, motivo, instante_registro,"
                                                + " ator_usuario_id, ator_login)"
                                                + " VALUES (?, ?, ?, now(), ?, ?)",
                                        c.funcionario().getFuncionario().getId(),
                                        c.registroId(),
                                        MOTIVO,
                                        c.autor().getId(),
                                        c.autor().getLogin()))
                .rootCause()
                .hasMessageContaining("pedido_id");
    }

    // ── imutável: a aplicação e até o dono ──────────────────────────────

    @Test
    @DisplayName("a aplicação e até o dono não alteram nem apagam uma desconsideração")
    void imutavel() {
        Cenario c = cenario();
        inserirDoRegistro(c, c.registroId(), MOTIVO);
        Long id =
                comoAplicacao()
                        .queryForObject(
                                "SELECT id FROM desconsideracao_marcacao WHERE registro_ponto_id = ?",
                                Long.class,
                                c.registroId());
        String alterar =
                "UPDATE desconsideracao_marcacao SET motivo = 'outro motivo qualquer' WHERE id = ?";
        String apagar = "DELETE FROM desconsideracao_marcacao WHERE id = ?";

        assertThatThrownBy(() -> comoAplicacao().update(alterar, id))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().update(apagar, id))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().execute("TRUNCATE TABLE desconsideracao_marcacao"))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> dono.jdbc().update(alterar, id)).hasMessageContaining(GATILHO);
        assertThatThrownBy(() -> dono.jdbc().update(apagar, id)).hasMessageContaining(GATILHO);
        assertThatThrownBy(() ->
                        dono.jdbc().execute("TRUNCATE TABLE desconsideracao_marcacao CASCADE"))
                .hasMessageContaining(GATILHO);
        assertThat(
                        comoAplicacao()
                                .queryForObject(
                                        "SELECT motivo FROM desconsideracao_marcacao WHERE id = ?",
                                        String.class,
                                        id))
                .isEqualTo(MOTIVO);
    }

    // ── a trilha aceita o tipo novo ─────────────────────────────────────

    @Test
    @DisplayName("a trilha aceita o evento MARCACAO_DESCONSIDERADA")
    void trilhaAceitaOTipoNovo() {
        Usuario autor = criarUsuario(Perfil.ADMIN);

        assertThatCode(() ->
                        comoAplicacao()
                                .update(
                                        "INSERT INTO evento_arp (tipo, instante, fuso_minutos,"
                                                + " ator_usuario_id, ator_login, detalhe)"
                                                + " VALUES ('MARCACAO_DESCONSIDERADA', now(), -180, ?, ?,"
                                                + " 'registro=1')",
                                        autor.getId(),
                                        autor.getLogin()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("o erro do banco não devolve a linha recusada, que iria para o log")
    void erroDoBancoSemALinha() {
        Cenario c = cenario();

        assertThatThrownBy(() -> inserirDoRegistro(c, c.registroId(), "sigiloso"))
                .hasMessageContaining("ck_desconsideracao_motivo")
                .hasMessageNotContaining("sigiloso");
    }

    // ── permissão nova ──────────────────────────────────────────────────

    @Test
    @DisplayName("ADMIN e RH recebem TRATAR_MARCACAO por padrão; funcionário e auditor, não")
    void permissaoPadrao() {
        assertThat(permitido("ADMIN")).isTrue();
        assertThat(permitido("RH")).isTrue();
        assertThat(permitido("FUNCIONARIO")).isFalse();
        assertThat(
                        comoAplicacao()
                                .queryForObject(
                                        "SELECT count(*) FROM permissoes_perfil WHERE perfil = 'AUDITOR'",
                                        Long.class))
                .isZero();
    }

    private Boolean permitido(String perfil) {
        return comoAplicacao()
                .queryForObject(
                        "SELECT permitido FROM permissoes_perfil WHERE recurso = 'TRATAR_MARCACAO'"
                                + " AND perfil = ?",
                        Boolean.class,
                        perfil);
    }
}
