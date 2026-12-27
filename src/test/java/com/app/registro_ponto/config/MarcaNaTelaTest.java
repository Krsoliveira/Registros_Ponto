package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * A aba e o aplicativo instalável usam o calendário azul (#259). A marca das telas precisa ser o
 * mesmo arquivo, senão o login e a barra lateral mostram outro desenho (#282).
 */
class MarcaNaTelaTest {

    private static final List<String> PAGINAS =
            List.of("index.html", "dashboard.html", "trocar-senha.html", "esqueci-senha.html");

    @Test
    @DisplayName("as telas usam a mesma marca do favicon")
    void telasUsamAMarcaDoFavicon() throws IOException {
        for (String pagina : PAGINAS) {
            String html = ler("static/" + pagina);
            assertThat(html).as(pagina).contains("<img src=\"/favicon.svg\"");
            assertThat(html).as(pagina).doesNotContain("marca-relogio");
        }
        assertThat(new ClassPathResource("static/img/marca-relogio.svg").exists()).isFalse();
    }

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }
}
