package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * A RN-04 mantém a marcação comum durante as férias. O texto da aba do RH não pode voltar a dizer
 * que ela fica indisponível (#276).
 */
class FeriasNaTelaTest {

    @Test
    @DisplayName("a aba Férias diz que a marcação comum segue disponível")
    void textoDaAbaSegueARn04() throws IOException {
        String html =
                StreamUtils.copyToString(
                        new ClassPathResource("static/dashboard.html").getInputStream(),
                        StandardCharsets.UTF_8);

        int inicio = html.indexOf("id=\"view-ferias\"");
        int fim = html.indexOf("</section>", inicio);
        assertThat(inicio).isPositive();
        assertThat(fim).isGreaterThan(inicio);

        assertThat(html.substring(inicio, fim))
                .contains(
                        "Durante as férias, a jornada esperada é zero. Se houver trabalho, a marcação comum continua disponível e a ocorrência é sinalizada ao RH.")
                .doesNotContain("marcação comum fica indisponível");
    }
}
