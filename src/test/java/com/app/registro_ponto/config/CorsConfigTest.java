package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

class CorsConfigTest {

    private final CorsConfig config = new CorsConfig();

    private CorsConfiguration configuracaoDe(List<String> origens, String caminho) {
        CorsConfigurationSource fonte = config.corsConfigurationSource(origens);
        return ((UrlBasedCorsConfigurationSource) fonte).getCorsConfigurations().get(caminho);
    }

    @Test
    @DisplayName("sem origens configuradas não existe configuração de CORS (só mesma origem)")
    void padraoSemCors() {
        assertThat(configuracaoDe(List.of(), "/api/**")).isNull();
        assertThat(configuracaoDe(List.of(" ", ""), "/api/**")).isNull();
    }

    @Test
    @DisplayName(
            "as origens listadas valem só para /api, sem credenciais e com métodos e cabeçalhos mínimos")
    void configuracaoRestrita() {
        CorsConfiguration c = configuracaoDe(List.of("https://app.exemplo.com"), "/api/**");

        assertThat(c.getAllowedOrigins()).containsExactly("https://app.exemplo.com");
        assertThat(c.getAllowCredentials()).isFalse();
        assertThat(c.getAllowedHeaders())
                .containsExactlyInAnyOrder("Authorization", "Content-Type");
        assertThat(c.getAllowedMethods()).doesNotContain("TRACE", "CONNECT");
        assertThat(configuracaoDe(List.of("https://app.exemplo.com"), "/**")).isNull();
    }

    @Test
    @DisplayName("normaliza maiúsculas e espaços, e aceita porta")
    void normaliza() {
        assertThat(CorsConfig.validar(List.of(" HTTPS://App.Exemplo.com:8443 ")))
                .containsExactly("https://app.exemplo.com:8443");
    }

    @Test
    @DisplayName("http só é aceito para localhost")
    void httpSoParaLocalhost() {
        assertThat(CorsConfig.validar(List.of("http://localhost:3000", "http://127.0.0.1:5173")))
                .hasSize(2);
        assertThatThrownBy(() -> CorsConfig.validar(List.of("http://app.exemplo.com")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("curinga, caminho, consulta, credencial na URL e lixo são recusados na subida")
    void recusaOrigensPerigosasOuMalFormadas() {
        for (String ruim :
                List.of(
                        "*",
                        "https://*.exemplo.com",
                        "https://app.exemplo.com/painel",
                        "https://app.exemplo.com?x=1",
                        "https://app.exemplo.com#x",
                        "https://usuario@app.exemplo.com",
                        "app.exemplo.com",
                        "ftp://app.exemplo.com",
                        "null")) {
            assertThatThrownBy(() -> CorsConfig.validar(List.of(ruim)))
                    .as("origem %s", ruim)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Origem de CORS inválida");
        }
    }
}
