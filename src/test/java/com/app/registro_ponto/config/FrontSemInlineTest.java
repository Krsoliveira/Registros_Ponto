package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * #102: a CSP do servidor não admite script nem estilo inline. Este teste falha se alguém voltar a
 * colocar style=, onclick=, script ou estilo inline, ou a carregar algo de fora do domínio, antes
 * de a tela quebrar no navegador.
 */
class FrontSemInlineTest {

    private static final List<String> PAGINAS =
            List.of(
                    "static/index.html",
                    "static/dashboard.html",
                    "static/trocar-senha.html",
                    "static/esqueci-senha.html");
    private static final List<String> SCRIPTS =
            List.of(
                    "static/js/api.js",
                    "static/js/auth.js",
                    "static/js/dashboard.js",
                    "static/js/acessos.js",
                    "static/js/espelho.js",
                    "static/js/senha-visivel.js",
                    "static/js/padrao-jornada.js",
                    "static/js/escalas.js",
                    "static/js/tratamento.js",
                    "static/js/pwa.js",
                    "static/sw.js",
                    "static/js/bloqueio-ui.js",
                    "static/js/tabelas-responsivas.js",
                    "static/js/estados.js",
                    "static/js/acessibilidade.js",
                    "static/js/ferias.js",
                    "static/js/trocar-senha.js",
                    "static/js/esqueci-senha.js");

    private static final Pattern ESTILO_INLINE =
            Pattern.compile("\sstyle\s*=", Pattern.CASE_INSENSITIVE);
    private static final Pattern MANIPULADOR_INLINE =
            Pattern.compile(
                    "\son(click|change|input|submit|load|error|focus|blur|keydown|keyup)\s*=",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern ELEMENTO_STYLE =
            Pattern.compile("<style[\s>]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_INLINE =
            Pattern.compile("<script(?![^>]*\ssrc=)[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern RECURSO_EXTERNO =
            Pattern.compile("(?:src|href)\s*=\s*\"https?://", Pattern.CASE_INSENSITIVE);

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName(
            "as páginas não têm style=, manipulador, <style>, script inline nem recurso externo")
    void paginasLimpas() throws IOException {
        for (String pagina : PAGINAS) {
            String html = ler(pagina);

            assertThat(ESTILO_INLINE.matcher(html).find()).as(pagina + " tem style=").isFalse();
            assertThat(MANIPULADOR_INLINE.matcher(html).find())
                    .as(pagina + " tem manipulador inline")
                    .isFalse();
            assertThat(ELEMENTO_STYLE.matcher(html).find()).as(pagina + " tem <style>").isFalse();
            assertThat(SCRIPT_INLINE.matcher(html).find())
                    .as(pagina + " tem script inline")
                    .isFalse();
            assertThat(RECURSO_EXTERNO.matcher(html).find())
                    .as(pagina + " carrega recurso de fora do domínio")
                    .isFalse();
        }
    }

    @Test
    @DisplayName("o HTML que os scripts geram também não tem style= nem manipulador inline")
    void scriptsLimpos() throws IOException {
        for (String script : SCRIPTS) {
            String js = ler(script);

            assertThat(ESTILO_INLINE.matcher(js.replace(".style", "")).find())
                    .as(script + " gera style=")
                    .isFalse();
            assertThat(js)
                    .as(script + " gera manipulador inline")
                    .doesNotContainPattern("on(click|change|input|submit)=");
            assertThat(js)
                    .as(script + " usa eval")
                    .doesNotContain("eval(")
                    .doesNotContain("new Function(");
        }
    }
}
