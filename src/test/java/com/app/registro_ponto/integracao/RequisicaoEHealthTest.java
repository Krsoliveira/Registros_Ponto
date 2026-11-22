package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.observabilidade.FiltroDeRequisicao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

/** #94: id de requisição em toda resposta e sondas de saúde abertas, mas sem detalhe. */
class RequisicaoEHealthTest extends IntegracaoBase {

    private static final String UUID_REGEX =
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    private static String idDe(MockHttpServletResponse r) {
        return r.getHeader(FiltroDeRequisicao.CABECALHO);
    }

    // ── X-Request-Id ────────────────────────────────────────────

    @Test
    @DisplayName("resposta de sucesso traz um X-Request-Id novo a cada chamada")
    void idEmSucessoEUnico() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        String primeiro = idDe(consultar(token, "/api/ponto/registros").andReturn().getResponse());
        String segundo = idDe(consultar(token, "/api/ponto/registros").andReturn().getResponse());

        assertThat(primeiro).matches(UUID_REGEX);
        assertThat(segundo).matches(UUID_REGEX).isNotEqualTo(primeiro);
    }

    @Test
    @DisplayName("respostas recusadas também carregam o id: 401, 403, 404 e 429")
    void idEmRespostasRecusadas() throws Exception {
        Usuario funcionario = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(funcionario);

        MockHttpServletResponse semToken =
                consultar(null, "/api/funcionarios").andReturn().getResponse();
        MockHttpServletResponse semPermissao =
                consultar(token, "/api/auditoria/funcionarios").andReturn().getResponse();
        MockHttpServletResponse inexistente =
                consultar(token, "/api/rota-que-nao-existe").andReturn().getResponse();

        assertThat(semToken.getStatus()).isIn(401, 403);
        assertThat(semPermissao.getStatus()).isEqualTo(403);
        assertThat(inexistente.getStatus()).isEqualTo(404);
        assertThat(idDe(semToken)).matches(UUID_REGEX);
        assertThat(idDe(semPermissao)).matches(UUID_REGEX);
        assertThat(idDe(inexistente)).matches(UUID_REGEX);

        String ip = "10.250.0.9";
        MockHttpServletResponse limitada = null;
        for (int i = 0; i < 6; i++) {
            limitada =
                    mvc.perform(
                                    post("/api/auth/login")
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(credenciais(funcionario.getLogin(), "errada"))
                                            .with(r -> {
                                                r.setRemoteAddr(ip);
                                                return r;
                                            }))
                            .andReturn()
                            .getResponse();
        }
        assertThat(limitada.getStatus()).isEqualTo(429);
        assertThat(idDe(limitada)).matches(UUID_REGEX);
    }

    @Test
    @DisplayName("o id enviado pelo cliente é ignorado: o servidor sempre gera o seu")
    void idDoClienteNaoEConfiavel() throws Exception {
        String forjado = "00000000-aaaa-bbbb-cccc-111111111111\nFALSO";

        MockHttpServletResponse r =
                mvc.perform(
                                get("/actuator/health/liveness")
                                        .header(FiltroDeRequisicao.CABECALHO, forjado))
                        .andReturn()
                        .getResponse();

        assertThat(idDe(r)).matches(UUID_REGEX).isNotEqualTo(forjado);
    }

    // ── saúde ───────────────────────────────────────────────────

    @Test
    @DisplayName("liveness e readiness respondem 200 sem autenticação e só com o status")
    void sondasAbertasSemDetalhe() throws Exception {
        for (String sonda :
                new String[] {"/actuator/health/liveness", "/actuator/health/readiness"}) {
            MockHttpServletResponse r = mvc.perform(get(sonda)).andReturn().getResponse();

            assertThat(r.getStatus()).as(sonda).isEqualTo(200);
            assertThat(r.getContentAsString()).as(sonda).isEqualTo("{\"status\":\"UP\"}");
        }
    }

    @Test
    @DisplayName("a saúde geral também não revela componentes (banco, disco, versão)")
    void saudeGeralSemComponentes() throws Exception {
        MockHttpServletResponse r = mvc.perform(get("/actuator/health")).andReturn().getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .doesNotContainIgnoringCase("components")
                .doesNotContainIgnoringCase("postgres")
                .doesNotContainIgnoringCase("diskSpace");
    }

    @Test
    @DisplayName("os outros endpoints do Actuator não existem para ninguém, nem para o admin")
    void outrosEndpointsNaoSaoExpostos() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        for (String caminho :
                new String[] {
                    "/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/metrics"
                }) {
            assertThat(consultar(null, caminho).andReturn().getResponse().getStatus())
                    .as(caminho + " anônimo")
                    .isIn(401, 403, 404);
            assertThat(consultar(admin, caminho).andReturn().getResponse().getStatus())
                    .as(caminho + " admin")
                    .isEqualTo(404);
        }
    }
}
