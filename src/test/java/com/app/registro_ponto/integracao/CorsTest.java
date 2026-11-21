package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

/** CORS por lista de origens, com a cadeia de segurança real. A suíte libera só uma origem. */
class CorsTest extends IntegracaoBase {

    private static final String PERMITIDA = PostgresTestConfig.ORIGEM_PERMITIDA;
    private static final String OUTRA = "https://site-malicioso.example";
    private static final String ACAO = "Access-Control-Allow-Origin";
    private static final AtomicInteger FAIXA = new AtomicInteger(1);

    private static String ipNovo() {
        int n = FAIXA.getAndIncrement();
        return "10.210." + (n / 250) + "." + (n % 250 + 1);
    }

    private MockHttpServletResponse preVoo(String origem, String metodo) throws Exception {
        return mvc.perform(
                        options("/api/auth/login")
                                .header("Origin", origem)
                                .header("Access-Control-Request-Method", metodo)
                                .header(
                                        "Access-Control-Request-Headers",
                                        "authorization,content-type"))
                .andReturn()
                .getResponse();
    }

    private MockHttpServletResponse login(String origem, String ip, String login, String senha)
            throws Exception {
        var req =
                post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciais(login, senha))
                        .with(r -> {
                            r.setRemoteAddr(ip);
                            return r;
                        });
        if (origem != null) {
            req.header("Origin", origem);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    @Test
    @DisplayName("pré-voo da origem permitida é aceito, com a origem refletida e sem credenciais")
    void preVooPermitido() throws Exception {
        MockHttpServletResponse r = preVoo(PERMITIDA, "POST");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader(ACAO)).isEqualTo(PERMITIDA);
        assertThat(r.getHeader("Access-Control-Allow-Methods")).contains("POST");
        assertThat(r.getHeader("Access-Control-Allow-Credentials")).isNull();
    }

    @Test
    @DisplayName("pré-voo de origem não listada é recusado e não recebe cabeçalho de CORS")
    void preVooRecusado() throws Exception {
        MockHttpServletResponse r = preVoo(OUTRA, "POST");

        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getHeader(ACAO)).isNull();
    }

    @Test
    @DisplayName("a origem nunca é liberada com curinga")
    void semCuringa() throws Exception {
        assertThat(preVoo(PERMITIDA, "POST").getHeader(ACAO)).isNotEqualTo("*");
        assertThat(preVoo("null", "POST").getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("método fora da lista no pré-voo é recusado")
    void metodoForaDaLista() throws Exception {
        assertThat(preVoo(PERMITIDA, "TRACE").getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("requisição da origem não listada é recusada")
    void requisicaoDeOrigemNaoListada() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse r = login(OUTRA, ipNovo(), u.getLogin(), SENHA);

        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getHeader(ACAO)).isNull();
    }

    @Test
    @DisplayName(
            "a resposta 401 da origem permitida traz o cabeçalho (o navegador consegue ler o erro)")
    void erroDeLoginTrazCors() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse r = login(PERMITIDA, ipNovo(), u.getLogin(), "errada");

        assertThat(r.getStatus()).isEqualTo(401);
        assertThat(r.getHeader(ACAO)).isEqualTo(PERMITIDA);
    }

    @Test
    @DisplayName("a resposta 429 do limite de login também traz o cabeçalho de CORS")
    void bloqueioTrazCors() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();
        for (int i = 0; i < 5; i++) {
            login(PERMITIDA, ip, u.getLogin(), "errada");
        }

        MockHttpServletResponse r = login(PERMITIDA, ip, u.getLogin(), "errada");

        assertThat(r.getStatus()).isEqualTo(429);
        assertThat(r.getHeader(ACAO)).isEqualTo(PERMITIDA);
    }

    @Test
    @DisplayName("o cabeçalho com o total das listagens é exposto à origem permitida")
    void expoeOTotalDasListagens() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));

        MockHttpServletResponse r =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .get("/api/funcionarios?tamanho=1")
                                        .header("Authorization", "Bearer " + rh)
                                        .header("Origin", PERMITIDA))
                        .andReturn()
                        .getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader("Access-Control-Expose-Headers")).contains("X-Total-Count");
    }

    @Test
    @DisplayName("sem cabeçalho Origin (mesma origem, curl) nada muda")
    void semOrigem() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse r = login(null, ipNovo(), u.getLogin(), SENHA);

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader(ACAO)).isNull();
    }
}
