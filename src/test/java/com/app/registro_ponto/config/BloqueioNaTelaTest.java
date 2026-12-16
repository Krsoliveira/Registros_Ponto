package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;

/**
 * As três telas que o limitador responde com 429 (login, troca de senha e "esqueci minha senha")
 * carregam o script da contagem antes do próprio script e o usam quando recebem o 429. O
 * comportamento no navegador não tem teste automatizado (#105).
 */
class BloqueioNaTelaTest {

    private static String ler(String caminho) throws IOException {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "{0} trata o 429 com contagem")
    @CsvSource({
        "index.html, js/auth.js",
        "trocar-senha.html, js/trocar-senha.js",
        "esqueci-senha.html, js/esqueci-senha.js"
    })
    @DisplayName("as telas com limite de tentativas tratam o 429")
    void tela(String pagina, String script) throws IOException {
        String html = ler("static/" + pagina);

        assertThat(html.indexOf("js/bloqueio-ui.js")).isPositive().isLessThan(html.indexOf(script));
        assertThat(ler("static/" + script)).contains("status === 429", "Bloqueio.iniciar(");
    }
}
