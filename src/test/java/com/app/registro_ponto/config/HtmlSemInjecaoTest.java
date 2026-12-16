package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Texto digitado por uma pessoa ou vindo do servidor nunca entra no HTML sem escape: quem cadastra
 * um nome com {@code <img>} ou aspas não pode alterar a página de quem o vê, mesmo com a CSP
 * segurando o script. Varre as linhas que montam HTML em todos os scripts do front. Para desenhar
 * texto sem HTML, prefira {@code textContent}.
 */
class HtmlSemInjecaoTest {

    private static final Pattern INTERPOLACAO = Pattern.compile("\\$\\{([^{}]*)\\}");

    private static final Pattern CAMPO_DE_TEXTO =
            Pattern.compile(
                    "\\b[a-z]\\w*\\.(nome|matricula|motivo|justificativa|login|endereco|nomeLocal"
                            + "|label|tipoLabel|codigo|grupoNome|perfil|perfilLabel|turno"
                            + "|cpfMascarado)\\b(?!\\s*(\\?|==|!=))|^\\s*msg\\b");

    private static final Pattern TAG_HTML = Pattern.compile("<[a-zA-Z/]");

    private static List<Resource> scripts() throws IOException {
        List<Resource> scripts =
                List.of(
                        new PathMatchingResourcePatternResolver()
                                .getResources("classpath:static/js/*.js"));
        assertThat(scripts).extracting(Resource::getFilename).contains("dashboard.js");
        return scripts;
    }

    @Test
    @DisplayName("nenhum script interpola texto livre em HTML sem escapeHtml")
    void semTextoCruEmHtml() throws IOException {
        List<String> achados = new ArrayList<>();
        for (Resource script : scripts()) {
            String[] linhas = script.getContentAsString(StandardCharsets.UTF_8).split("\\R");
            for (int i = 0; i < linhas.length; i++) {
                if (!TAG_HTML.matcher(linhas[i]).find()) {
                    continue;
                }
                Matcher interpolacao = INTERPOLACAO.matcher(linhas[i]);
                while (interpolacao.find()) {
                    String expressao = interpolacao.group(1);
                    // celulaDeLocal já escapa o nome do local por dentro.
                    if (expressao.contains("scapeHtml(")
                            || expressao.trim().startsWith("celulaDeLocal(")) {
                        continue;
                    }
                    if (CAMPO_DE_TEXTO.matcher(expressao).find()) {
                        achados.add(
                                "%s:%d ${%s}"
                                        .formatted(script.getFilename(), i + 1, expressao.trim()));
                    }
                }
            }
        }
        assertThat(achados).as("interpolações sem escapeHtml em HTML").isEmpty();
    }

    @Test
    @DisplayName("existe um só escapeHtml e ele escapa também as aspas, por causa dos atributos")
    void escapeCobreAtributos() throws IOException {
        StringBuilder tudo = new StringBuilder();
        for (Resource script : scripts()) {
            tudo.append(script.getContentAsString(StandardCharsets.UTF_8).replace("\r", ""));
        }
        Matcher funcoes =
                Pattern.compile("function (\\w*[eE]scapeHtml)\\(.*?\n}", Pattern.DOTALL)
                        .matcher(tudo);

        assertThat(funcoes.find()).isTrue();
        assertThat(funcoes.group()).contains("&quot;", "&#39;");
        assertThat(funcoes.find()).as("segunda cópia do escape").isFalse();
    }
}
