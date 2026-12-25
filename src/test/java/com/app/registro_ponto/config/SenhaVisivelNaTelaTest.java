package com.app.registro_ponto.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/** Todo campo de senha oferece o botão de mostrar: um campo novo sem ele quebra aqui. */
class SenhaVisivelNaTelaTest {

    private static final List<String> PAGINAS =
            List.of(
                    "static/index.html",
                    "static/trocar-senha.html",
                    "static/dashboard.html",
                    "static/esqueci-senha.html");
    private static final Pattern CAMPO_DE_SENHA =
            Pattern.compile("<input\\b[^>]*type=\"password\"[^>]*>");

    @Test
    void todoCampoDeSenhaPodeSerMostrado() throws IOException {
        int campos = 0;
        for (String pagina : PAGINAS) {
            String html =
                    StreamUtils.copyToString(
                            new ClassPathResource(pagina).getInputStream(), StandardCharsets.UTF_8);
            Matcher campo = CAMPO_DE_SENHA.matcher(html);
            while (campo.find()) {
                campos++;
                assertTrue(campo.group().contains("data-revelavel"), pagina + ": " + campo.group());
                assertTrue(html.contains("src=\"js/senha-visivel.js\""), pagina);
            }
        }
        // Login, três na troca de senha e um no cadastro: garante que o padrão acima achou os
        // campos.
        assertEquals(5, campos);
    }
}
