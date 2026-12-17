package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/**
 * #123: tudo que as páginas referenciam para instalar o aplicativo responde 200 sem login. Antes,
 * manifesto, service worker e ícones davam 403 ou 404 em toda abertura do login.
 */
class EstaticosDoAplicativoTest extends IntegracaoBase {

    private static final List<String> PAGINAS =
            List.of("index.html", "dashboard.html", "trocar-senha.html", "esqueci-senha.html");

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/manifest.webmanifest",
                "/sw.js",
                "/js/pwa.js",
                "/favicon.ico",
                "/favicon.svg",
                "/apple-touch-icon.png",
                "/img/marca-relogio.svg",
                "/icons/icon-192.png",
                "/icons/icon-512.png"
            })
    @DisplayName("os arquivos do aplicativo são públicos")
    void publicos(String caminho) throws Exception {
        assertThat(mvc.perform(get(caminho)).andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("tudo que as páginas e o manifesto apontam existe")
    void referenciasExistem() throws Exception {
        String manifesto = ler("static/manifest.webmanifest");
        Matcher icone = Pattern.compile("\"src\"\\s*:\\s*\"/([^\"]+)\"").matcher(manifesto);
        assertThat(manifesto).contains("\"192x192\"", "\"512x512\"");
        while (icone.find()) {
            assertThat(new ClassPathResource("static/" + icone.group(1)).exists())
                    .as(icone.group(1))
                    .isTrue();
        }
        for (String pagina : PAGINAS) {
            String html = ler("static/" + pagina);
            assertThat(html).as(pagina).contains("/manifest.webmanifest", "js/pwa.js");
            Matcher ref =
                    Pattern.compile("(?:href|src)=\"/([^\"#?]+\\.(?:svg|png|ico))\"").matcher(html);
            while (ref.find()) {
                assertThat(new ClassPathResource("static/" + ref.group(1)).exists())
                        .as(pagina + " -> " + ref.group(1))
                        .isTrue();
            }
        }
    }

    private static String ler(String caminho) throws Exception {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }
}
