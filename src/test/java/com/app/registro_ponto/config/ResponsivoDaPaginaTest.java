package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** #99: a página reflui no celular, a gaveta prende o foco e os alvos da marcação têm 44 px. */
class ResponsivoDaPaginaTest {

    private static String ler(String caminho) throws IOException {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("o celular reduz o relógio da marcação e amplia os alvos de toque")
    void relogioEAlvosNoCelular() throws IOException {
        String css = ler("static/css/style.css");
        assertThat(css).contains("font-size: 2.25rem").contains("min-height: 44px");
        assertThat(css).contains("width: 44px").contains("height: 44px");
    }

    @Test
    @DisplayName("a gaveta do celular prende o foco e fecha com Esc")
    void gavetaPrendeOFoco() throws IOException {
        String script = ler("static/js/dashboard.js");
        assertThat(script).contains("gaveta.inert").contains("principal.inert").contains("Escape");
    }
}
