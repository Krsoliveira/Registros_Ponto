package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * Em 1280 px o painel de férias é estreito. Os campos de data da {@code .field-row} precisam
 * encolher com a coluna, senão o painel ganha rolagem horizontal (#275).
 */
class FormularioFeriasLarguraTest {

    @Test
    @DisplayName("os campos da linha encolhem com a coluna")
    void camposDaLinhaEncolhem() throws IOException {
        String css =
                StreamUtils.copyToString(
                        new ClassPathResource("static/css/style.css").getInputStream(),
                        StandardCharsets.UTF_8);

        assertThat(css)
                .containsPattern("\\.field-row\\s*>\\s*\\*\\s*\\{[^}]*min-width:\\s*0")
                .containsPattern(
                        "\\.field-row\\s+input\\s*,\\s*\\.field-row\\s+select\\s*\\{[^}]*min-width:\\s*0");
    }
}
