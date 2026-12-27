package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** #106: o erro do login precisa ser anunciado e poder receber o foco. */
class LoginErroNaTelaTest {

    @Test
    @DisplayName("o aviso de erro do login é um alerta que recebe foco")
    void avisoDeErro() throws IOException {
        String html =
                new ClassPathResource("static/index.html")
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(html).contains("id=\"loginError\"", "role=\"alert\"", "tabindex=\"-1\"");
        String script =
                new ClassPathResource("static/js/auth.js")
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(script).contains("aviso.focus()");
    }
}
