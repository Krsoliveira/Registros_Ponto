package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** #100: estados de tela e confirmação no painel, sem alert nem confirm nativos. */
class EstadosDaTelaTest {

    private static String ler(String caminho) throws IOException {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("o painel carrega o aviso, o diálogo e o script de estados")
    void componentesNoPainel() throws IOException {
        String html = ler("static/dashboard.html");
        assertThat(html)
                .contains(
                        "id=\"avisoTela\"",
                        "aria-live=\"polite\"",
                        "id=\"dialogoConfirmacao\"",
                        "js/estados.js");
        String estados = ler("static/js/estados.js");
        assertThat(estados).contains("sem-permissao", "Retry-After", "showModal");
    }

    @Test
    @DisplayName("os scripts do painel não chamam alert nem confirm")
    void semDialogoNativo() throws IOException {
        for (String script :
                new String[] {
                    "static/js/dashboard.js",
                    "static/js/acessos.js",
                    "static/js/escalas.js",
                    "static/js/ferias.js",
                    "static/js/tratamento.js",
                    "static/js/estados.js"
                }) {
            String js = ler(script);
            assertThat(js).as(script).doesNotContain("alert(").doesNotContain("confirm(");
        }
    }
}
