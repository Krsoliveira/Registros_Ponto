package com.app.registro_ponto.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * CORS por lista de origens. Sem origens configuradas (o padrão), a API não envia cabeçalho de CORS
 * nenhum: só a mesma origem (o front servido pela própria aplicação) funciona no navegador. Origem
 * curinga ({@code *}) não existe: cada origem precisa estar escrita, e a lista é conferida na
 * subida.
 */
@Configuration
public class CorsConfig {

    private static final long SEGUNDOS_DE_CACHE_DO_PREVOO = 3600;
    private static final Set<String> HOSTS_LOCAIS = Set.of("localhost", "127.0.0.1", "[::1]");

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.origens-permitidas:}") List<String> origens) {
        UrlBasedCorsConfigurationSource fonte = new UrlBasedCorsConfigurationSource();
        List<String> validas = validar(origens);
        if (validas.isEmpty()) {
            return fonte;
        }
        CorsConfiguration configuracao = new CorsConfiguration();
        configuracao.setAllowedOrigins(validas);
        configuracao.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuracao.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // O token vai no cabeçalho Authorization, não em cookie: credenciais de navegador ficam
        // desligadas.
        configuracao.setAllowCredentials(false);
        // O total das listagens paginadas vem neste cabeçalho; sem expô-lo, o front de outra origem
        // não o lê.
        configuracao.setExposedHeaders(List.of("X-Total-Count"));
        configuracao.setMaxAge(SEGUNDOS_DE_CACHE_DO_PREVOO);
        fonte.registerCorsConfiguration("/api/**", configuracao);
        return fonte;
    }

    /** Aceita só {@code https://host[:porta]} (ou {@code http} para localhost); recusa o resto. */
    static List<String> validar(List<String> origens) {
        List<String> validas = new ArrayList<>();
        for (String bruta : origens) {
            if (bruta == null || bruta.isBlank()) {
                continue;
            }
            validas.add(normalizar(bruta.trim()));
        }
        return validas;
    }

    private static String normalizar(String origem) {
        URI uri;
        try {
            uri = new URI(origem);
        } catch (URISyntaxException e) {
            throw invalida(origem);
        }
        String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean semCaminho = uri.getRawPath() == null || uri.getRawPath().isEmpty();
        if (host.isEmpty()
                || !semCaminho
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null) {
            throw invalida(origem);
        }
        boolean local = HOSTS_LOCAIS.contains(host);
        boolean esquemaAceito = esquema.equals("https") || (esquema.equals("http") && local);
        if (!esquemaAceito) {
            throw invalida(origem);
        }
        return esquema + "://" + host + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
    }

    private static IllegalArgumentException invalida(String origem) {
        return new IllegalArgumentException(
                "Origem de CORS inválida em app.cors.origens-permitidas: '"
                        + origem
                        + "'. Use https://host[:porta] (http só para localhost), sem caminho e sem"
                        + " curinga.");
    }
}
