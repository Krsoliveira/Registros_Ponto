package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

/**
 * #111: cabeçalhos de segurança em toda resposta (sucesso, erro e recusa) e cache por tipo de
 * recurso. O teste falha se um cabeçalho sumir.
 */
class CabecalhosDeSegurancaTest extends IntegracaoBase {

    @Autowired private WebApplicationContext contexto;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private jakarta.servlet.Filter cadeiaDeSeguranca;

    @Autowired private FilterRegistrationBean<ShallowEtagHeaderFilter> etagDosEstaticos;

    private MockMvc comEtag;

    @BeforeEach
    void montarComOFiltroDeEtag() {
        comEtag =
                MockMvcBuilders.webAppContextSetup(contexto)
                        .addFilters(cadeiaDeSeguranca)
                        // Os mesmos caminhos do registro real: se mudarem, o ETag some e o teste
                        // falha.
                        .addFilter(
                                etagDosEstaticos.getFilter(),
                                etagDosEstaticos.getUrlPatterns().toArray(String[]::new))
                        .build();
    }

    private static void exigirCabecalhosDeSeguranca(MockHttpServletResponse r, String onde) {
        assertThat(r.getHeader("X-Content-Type-Options")).as(onde).isEqualTo("nosniff");
        assertThat(r.getHeader("X-Frame-Options")).as(onde).isEqualTo("DENY");
        assertThat(r.getHeader("Referrer-Policy"))
                .as(onde)
                .isEqualTo("strict-origin-when-cross-origin");
        assertThat(r.getHeader("Permissions-Policy"))
                .as(onde)
                .isEqualTo("geolocation=(self), camera=(), microphone=()");
        assertThat(r.getHeader("Cross-Origin-Opener-Policy")).as(onde).isEqualTo("same-origin");
        assertThat(r.getHeader("Content-Security-Policy"))
                .as(onde)
                .contains("frame-ancestors 'none'");
    }

    @Test
    @DisplayName(
            "a CSP fecha tudo no próprio domínio: sem unsafe-inline, unsafe-eval nem origem externa")
    void politicaDeConteudoRestrita() throws Exception {
        MockHttpServletResponse r =
                comEtag.perform(get("/dashboard.html")).andReturn().getResponse();

        String csp = r.getHeader("Content-Security-Policy");

        assertThat(csp)
                .contains("default-src 'self'")
                .contains("script-src 'self'")
                .contains("style-src 'self'")
                .contains("font-src 'self'")
                .contains("connect-src 'self'")
                .contains("object-src 'none'")
                .contains("base-uri 'self'")
                .contains("form-action 'self'")
                .contains("frame-ancestors 'none'")
                .contains("require-trusted-types-for 'script'")
                .contains("trusted-types dompurify ponto-sw")
                .doesNotContain("unsafe-inline")
                .doesNotContain("unsafe-eval")
                .doesNotContain("http:")
                .doesNotContain("https:")
                .doesNotContain("*");
    }

    @Test
    @DisplayName(
            "fontes, ícones e Chart.js saem do próprio domínio, sem login, com cache de um ano")
    void arquivosDeTerceirosLocais() throws Exception {
        for (String caminho :
                List.of(
                        "/vendor/chartjs-4.4.4/chart.umd.js",
                        "/vendor/bootstrap-icons-1.11.3/bootstrap-icons.min.css",
                        "/vendor/bootstrap-icons-1.11.3/fonts/bootstrap-icons.woff2",
                        "/vendor/inter-5.1.1/inter-latin-wght-normal.woff2")) {
            MockHttpServletResponse r = comEtag.perform(get(caminho)).andReturn().getResponse();

            assertThat(r.getStatus()).as(caminho).isEqualTo(200);
            assertThat(r.getHeader("Cache-Control"))
                    .as(caminho)
                    .contains("max-age=31536000")
                    .contains("immutable");
            exigirCabecalhosDeSeguranca(r, caminho);
        }
    }

    @Test
    @DisplayName("páginas, scripts e estilos trazem os cabeçalhos de segurança")
    void estaticos() throws Exception {
        for (String caminho :
                List.of("/index.html", "/dashboard.html", "/js/api.js", "/css/style.css")) {
            MockHttpServletResponse r = comEtag.perform(get(caminho)).andReturn().getResponse();

            assertThat(r.getStatus()).as(caminho).isEqualTo(200);
            exigirCabecalhosDeSeguranca(r, caminho);
        }
    }

    @Test
    @DisplayName("a API traz os cabeçalhos em sucesso e em recusa (401 e 403), e nunca é guardada")
    void api() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        MockHttpServletResponse sucesso =
                consultar(token, "/api/ponto/registros").andReturn().getResponse();
        MockHttpServletResponse naoAutenticada =
                consultar(null, "/api/ponto/registros").andReturn().getResponse();
        MockHttpServletResponse semPermissao =
                consultar(token, "/api/funcionarios").andReturn().getResponse();
        MockHttpServletResponse login =
                mvc.perform(
                                post("/api/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(credenciais("ninguem", "Senha-errada-1a")))
                        .andReturn()
                        .getResponse();

        assertThat(sucesso.getStatus()).isEqualTo(200);
        assertThat(semPermissao.getStatus()).isEqualTo(403);
        assertThat(login.getStatus()).isEqualTo(401);
        for (MockHttpServletResponse r : List.of(sucesso, naoAutenticada, semPermissao, login)) {
            exigirCabecalhosDeSeguranca(r, "API " + r.getStatus());
            assertThat(r.getHeader("Cache-Control")).contains("no-store");
        }
    }

    @Test
    @DisplayName("páginas e scripts sempre revalidam e voltam 304 quando nada mudou")
    void cacheDosEstaticos() throws Exception {
        for (String caminho : List.of("/index.html", "/js/api.js", "/css/style.css")) {
            MockHttpServletResponse primeira =
                    comEtag.perform(get(caminho)).andReturn().getResponse();

            assertThat(primeira.getHeader("Cache-Control")).as(caminho).contains("no-cache");
            assertThat(primeira.getHeader("Cache-Control")).as(caminho).doesNotContain("no-store");
            String etag = primeira.getHeader("ETag");
            assertThat(etag).as(caminho).isNotBlank();

            MockHttpServletResponse segunda =
                    comEtag.perform(get(caminho).header("If-None-Match", etag))
                            .andReturn()
                            .getResponse();

            assertThat(segunda.getStatus()).as(caminho).isEqualTo(304);
        }
    }

    @Test
    @DisplayName("quem mudou o arquivo recebe o conteúdo novo: ETag diferente não dá 304")
    void etagDiferenteNaoDa304() throws Exception {
        MockHttpServletResponse r =
                comEtag.perform(get("/js/api.js").header("If-None-Match", "\"antigo\""))
                        .andReturn()
                        .getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString()).isNotBlank();
    }
}
