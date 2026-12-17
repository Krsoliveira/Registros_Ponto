package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * #111: página e script nunca podem aparecer velhos depois de um deploy. O service worker não pode
 * servir JS ou CSS do cache antes de perguntar à rede, e a API nunca entra no cache (ponto, sessão
 * e relatórios ficam sempre na rede). A política é lida do próprio {@code sw.js}.
 */
class ServiceWorkerTest {

    private static String serviceWorker() throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource("static/sw.js").getInputStream(), StandardCharsets.UTF_8);
    }

    private static List<String> destinos(String js, String constante) {
        Matcher m =
                Pattern.compile("const\\s+" + constante + "\\s*=\\s*\\[([^\\]]*)\\]").matcher(js);
        assertThat(m.find()).as("sw.js deve declarar " + constante).isTrue();
        return Arrays.stream(m.group(1).split(","))
                .map(s -> s.trim().replace("'", "").replace("\"", ""))
                .filter(s -> !s.isEmpty())
                .toList();
    }

    @Test
    @DisplayName("página, script e estilo vão primeiro à rede; só fonte e imagem revalidam depois")
    void scriptEEstiloNaoSaoServidosVelhos() throws IOException {
        String js = serviceWorker();

        assertThat(destinos(js, "REDE_PRIMEIRO")).contains("document", "script", "style");
        assertThat(destinos(js, "REVALIDA_DEPOIS"))
                .containsExactlyInAnyOrder("font", "image")
                .doesNotContain("script", "style", "document");
    }

    @Test
    @DisplayName("a API e o Actuator ficam fora do cache e só GET da mesma origem é tratado")
    void apiForaDoCache() throws IOException {
        String js = serviceWorker();

        assertThat(js).contains("startsWith('/api/')").contains("startsWith('/actuator/')");
        assertThat(js)
                .contains("pedido.method !== 'GET'")
                .contains("url.origin !== self.location.origin");
    }
}
