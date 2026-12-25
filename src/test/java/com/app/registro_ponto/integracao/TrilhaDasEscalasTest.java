package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Quem cria, altera ou desativa uma escala deixa rastro na trilha imutável: a escala gera as
 * marcações declaradas, então quem mexeu nela e quando precisa constar.
 */
class TrilhaDasEscalasTest extends IntegracaoBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();

    @Autowired private DataSource fonte;

    @Test
    @DisplayName("criar, alterar e desativar uma escala deixa um evento cada, com o autor")
    void umEventoPorOperacao() throws Exception {
        Usuario rh = criarUsuario(Perfil.RH);
        String token = entrar(rh);
        long estabelecimento = criarEstabelecimento().getId();
        String nome = "Trilha " + SEQUENCIA.incrementAndGet();

        long id = criar(token, estabelecimento, nome, "08:00", "12:00", "13:00", "17:00");
        assertThat(
                        status(
                                substituir(
                                        token,
                                        id,
                                        estabelecimento,
                                        nome + " b",
                                        "08:00",
                                        "12:00",
                                        "13:00",
                                        "16:00")))
                .isEqualTo(200);
        assertThat(status(desativar(token, id))).isEqualTo(204);

        List<Map<String, Object>> eventos = eventosDa(id);
        assertThat(eventos)
                .extracting(e -> e.get("tipo"))
                .containsExactly("ESCALA_CRIADA", "ESCALA_ATUALIZADA", "ESCALA_DESATIVADA");
        assertThat(eventos)
                .allSatisfy(e -> {
                    assertThat(e.get("ator_login")).isEqualTo(rh.getLogin());
                    assertThat(e.get("detalhe").toString())
                            .startsWith(
                                    "escala=" + id + ";estabelecimento=" + estabelecimento + ";");
                });
        assertThat(eventos.get(0).get("detalhe").toString()).contains(nome).contains("17:00");
        // a alteração guarda o antes e o depois: quem mudou a saída de 17:00 para 16:00
        assertThat(eventos.get(1).get("detalhe").toString())
                .contains("antes=")
                .contains("depois=")
                .contains(nome + " b");
    }

    @Test
    @DisplayName("pedido recusado não deixa evento")
    void recusadoNaoDeixaEvento() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String token = entrar(admin);

        MockHttpServletResponse foraDeOrdem =
                enviar(
                                token,
                                "/api/escalas",
                                corpo(
                                        criarEstabelecimento().getId(),
                                        "Invertida",
                                        "17:00",
                                        "13:00",
                                        "12:00",
                                        "08:00"))
                        .andReturn()
                        .getResponse();

        assertThat(foraDeOrdem.getStatus()).isEqualTo(400);
        assertThat(totalDeEventosDe(admin)).isZero();
    }

    // ── apoio ───────────────────────────────────────────────────────────

    private long criar(String token, long estabelecimento, String nome, String... horas)
            throws Exception {
        MockHttpServletResponse r =
                enviar(
                                token,
                                "/api/escalas",
                                corpo(
                                        estabelecimento,
                                        nome,
                                        horas[0],
                                        horas[1],
                                        horas[2],
                                        horas[3]))
                        .andReturn()
                        .getResponse();
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return JSON.readTree(r.getContentAsString()).get("id").asLong();
    }

    private org.springframework.test.web.servlet.ResultActions substituir(
            String token,
            long id,
            long estabelecimento,
            String nome,
            String e,
            String si,
            String ri,
            String sf)
            throws Exception {
        return substituir(token, "/api/escalas/" + id, corpo(estabelecimento, nome, e, si, ri, sf));
    }

    private org.springframework.test.web.servlet.ResultActions desativar(String token, long id)
            throws Exception {
        return alterar(token, "/api/escalas/" + id + "/desativar");
    }

    private static int status(org.springframework.test.web.servlet.ResultActions acao)
            throws Exception {
        return acao.andReturn().getResponse().getStatus();
    }

    private List<Map<String, Object>> eventosDa(long escalaId) {
        return new JdbcTemplate(fonte)
                .queryForList(
                        "SELECT tipo, ator_login, detalhe FROM evento_arp"
                                + " WHERE detalhe LIKE ? ORDER BY id",
                        "escala=" + escalaId + ";%");
    }

    private long totalDeEventosDe(Usuario ator) {
        return new JdbcTemplate(fonte)
                .queryForObject(
                        "SELECT count(*) FROM evento_arp WHERE ator_login = ?",
                        Long.class,
                        ator.getLogin());
    }

    static String corpo(
            long estabelecimento,
            String nome,
            String entrada,
            String saidaIntervalo,
            String retorno,
            String saida) {
        return ("{\"estabelecimentoId\":%d,\"nome\":\"%s\",\"entrada\":\"%s\","
                        + "\"saidaIntervalo\":\"%s\",\"retornoIntervalo\":\"%s\","
                        + "\"saidaFinal\":\"%s\"}")
                .formatted(estabelecimento, nome, entrada, saidaIntervalo, retorno, saida);
    }
}
