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

    @Test
    @DisplayName("o menu de Férias usa um ícone que a fonte de ícones desenha")
    void iconeDoMenuExisteNaFonte() throws IOException {
        String html = ler("static/dashboard.html");
        String fonte = ler("static/vendor/bootstrap-icons-1.11.3/bootstrap-icons.min.css");
        assertThat(html).contains("bi-umbrella").doesNotContain("bi-calendar-sun");
        assertThat(fonte).contains(".bi-umbrella::before");
    }

    @Test
    @DisplayName("os campos de data e hora usam o esquema escuro do navegador")
    void camposDeDataEHoraUsamEsquemaEscuro() throws IOException {
        String css = ler("static/css/style.css");
        assertThat(css).contains("color-scheme: dark");
        assertThat(css).contains("input[type='date']").contains("input[type='time']");
    }

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }
}
