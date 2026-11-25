package com.app.registro_ponto.config;

import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Fontes, ícones e Chart.js servidos do próprio domínio (#102). A versão está no nome da pasta
 * ({@code vendor/chartjs-4.4.4/}), então o arquivo nunca muda sob o mesmo endereço e pode ficar um
 * ano em cache, sem revalidar. Trocar a versão é trocar a pasta e as referências.
 */
@Configuration
public class CacheDosVendorConfig implements WebMvcConfigurer {

    private static final Duration UM_ANO = Duration.ofDays(365);

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registro) {
        registro.addResourceHandler("/vendor/**")
                .addResourceLocations("classpath:/static/vendor/")
                .setCacheControl(CacheControl.maxAge(UM_ANO).cachePublic().immutable());
    }
}
