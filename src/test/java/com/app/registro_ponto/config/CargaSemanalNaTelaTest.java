package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * A carga semanal aceita casas decimais (42,5 = 42h30). Num campo {@code type="number"}, o
 * navegador em inglês descarta a vírgula ("4,5" vira 45) e {@code parseInt} trunca o 42,5: este
 * teste impede as duas voltas.
 */
class CargaSemanalNaTelaTest {

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("os campos de carga são de texto, com teclado decimal e formato conferido")
    void camposAceitamVirgula() throws IOException {
        String html = ler("static/dashboard.html");

        for (String id : new String[] {"c-carga", "e-carga"}) {
            Matcher campo = Pattern.compile("<input[^>]*id=\"" + id + "\"[^>]*>").matcher(html);
            assertThat(campo.find()).as(id).isTrue();
            assertThat(campo.group())
                    .as(id)
                    .contains("type=\"text\"", "inputmode=\"decimal\"", "pattern=", "required")
                    .doesNotContain("type=\"number\"");
        }
    }

    @Test
    @DisplayName("o script lê a carga aceitando vírgula e mostra com vírgula")
    void scriptNaoTruncaACarga() throws IOException {
        String js = ler("static/js/dashboard.js");

        assertThat(js)
                .contains("lerCarga(document.getElementById('e-carga').value)")
                .contains("lerCarga(document.getElementById('c-carga').value)")
                .contains("value = cargaParaTexto(f.cargaHorariaSemanal)")
                .doesNotContain("parseInt(document.getElementById('e-carga').value")
                .doesNotContain("parseInt(document.getElementById('c-carga').value");
    }
}
