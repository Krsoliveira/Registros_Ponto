package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * Os scripts do painel dividem o mesmo escopo: uma função ou variável de topo com o nome de outra
 * substitui a primeira sem nenhum erro, conforme a ordem de carga.
 */
class NomesGlobaisNaTelaTest {

    private static final Pattern SCRIPT = Pattern.compile("<script src=\"(js/[^\"]+)\"");
    private static final Pattern DECLARACAO =
            Pattern.compile("(?m)^(?:async\\s+)?(?:function|const|let|var|class)\\s+(\\w+)");

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("nenhum nome de topo é declarado em dois scripts do painel")
    void semNomeRepetido() throws IOException {
        Map<String, List<String>> ondeEsta = new HashMap<>();
        Matcher script = SCRIPT.matcher(ler("static/dashboard.html"));
        while (script.find()) {
            String arquivo = script.group(1);
            Matcher nome = DECLARACAO.matcher(ler("static/" + arquivo));
            while (nome.find()) {
                ondeEsta.computeIfAbsent(nome.group(1), n -> new ArrayList<>()).add(arquivo);
            }
        }

        assertThat(ondeEsta).containsKey("escapeHtml");
        assertThat(ondeEsta.entrySet().stream().filter(e -> e.getValue().size() > 1).toList())
                .isEmpty();
    }
}
