package com.app.registro_ponto.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

/**
 * Cache das páginas e scripts (#111): sempre revalidar ({@code Cache-Control: no-cache}, definido
 * em {@code spring.web.resources.cache.cachecontrol}) com ETag, então o navegador pergunta antes de
 * usar a cópia e recebe 304 quando nada mudou. Uma tela antiga em cache nunca esconde um deploy (já
 * aconteceu com a troca de senha). A API não passa por aqui e continua em {@code no-store}.
 */
@Configuration
public class CacheDosEstaticosConfig {

    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> etagDosEstaticos() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> registro =
                new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        // "*.html" é o padrão de extensão do Servlet ("/*.html" não casa com nada). O "/" fica de
        // fora:
        // seria o servlet padrão e alcançaria a API.
        registro.addUrlPatterns("*.html", "/js/*", "/css/*", "/sw.js", "/manifest.webmanifest");
        registro.setName("etagDosEstaticos");
        return registro;
    }
}
