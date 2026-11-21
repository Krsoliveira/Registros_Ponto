package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

/**
 * A configuração base é a de produção: quem sobe a aplicação sem perfil nunca ganha os atalhos de
 * desenvolvimento (segredos efêmeros, Docker Compose).
 */
class ConfiguracaoPadraoTest {

    private static Properties carregar(String arquivo) throws IOException {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource(arquivo));
    }

    @Test
    @DisplayName("a configuração base não escolhe perfil padrão")
    void semPerfilPadrao() throws IOException {
        assertThat(carregar("application.properties")).doesNotContainKey("spring.profiles.default");
    }

    @Test
    @DisplayName("sem perfil ativo nenhum segredo efêmero é permitido")
    void semSegredoEfemero() throws IOException {
        assertThat(
                        carregar("application.properties")
                                .getProperty("app.seguranca.segredos-efemeros-permitidos"))
                .isEqualTo("false");
    }

    @Test
    @DisplayName("sem perfil ativo a aplicação não tenta subir o Docker Compose")
    void semDockerCompose() throws IOException {
        assertThat(carregar("application.properties").getProperty("spring.docker.compose.enabled"))
                .isEqualTo("false");
    }

    @Test
    @DisplayName("só o perfil dev liga os atalhos de desenvolvimento")
    void soODevLigaOsAtalhos() throws IOException {
        Properties dev = carregar("application-dev.properties");

        assertThat(dev.getProperty("app.seguranca.segredos-efemeros-permitidos")).isEqualTo("true");
        assertThat(dev.getProperty("spring.docker.compose.enabled")).isEqualTo("true");
    }
}
