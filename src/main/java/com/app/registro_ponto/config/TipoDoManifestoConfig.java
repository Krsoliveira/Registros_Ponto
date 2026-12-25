package com.app.registro_ponto.config;

import org.springframework.boot.web.server.MimeMappings;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.context.annotation.Configuration;

/** O manifesto do PWA precisa deste tipo; sem ele o navegador ignora o arquivo. */
@Configuration
public class TipoDoManifestoConfig
        implements WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> {

    @Override
    public void customize(ConfigurableServletWebServerFactory fabrica) {
        MimeMappings tipos = new MimeMappings();
        tipos.add("webmanifest", "application/manifest+json");
        fabrica.addMimeMappings(tipos);
    }
}
