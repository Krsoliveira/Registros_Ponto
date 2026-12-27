package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** #125: a tela de marcação mostra a precisão da localização e avisa quando ela é baixa. */
class PrecisaoDaLocalizacaoTest {

    private static String ler(String caminho) throws IOException {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("a marcação informa a precisão e a finalidade da localização")
    void precisaoNaMarcacao() throws IOException {
        String html = ler("static/dashboard.html");
        assertThat(html)
                .contains(
                        "id=\"geoStatus\"",
                        "aria-live=\"polite\"",
                        "A localização só é guardada para você e para a auditoria",
                        "informada pelo aparelho");
        String script = ler("static/js/dashboard.js");
        assertThat(script)
                .contains(
                        "pos.coords.accuracy",
                        "precisão de cerca de",
                        "Precisão baixa",
                        "Wi-Fi ou IP",
                        "Prosseguir sem GPS");
        assertThat(script).doesNotContain("toFixed(4)");
    }
}
