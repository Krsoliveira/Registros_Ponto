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
    @DisplayName("a inclusão de marcação esquecida vem desligada; só o ambiente de teste a liga")
    void inclusaoDeMarcacaoDesligadaPorPadrao() throws IOException {
        assertThat(
                        carregar("application.properties")
                                .getProperty("app.tratamento.inclusao-pelo-funcionario"))
                .isEqualTo("${TRATAMENTO_INCLUSAO_PELO_FUNCIONARIO:false}");
    }

    @Test
    @DisplayName("o token vale 12 horas: uma sessão esquecida não passa de um dia para o outro")
    void tokenDeDozeHoras() throws IOException {
        assertThat(carregar("application.properties").getProperty("jwt.expiration"))
                .isEqualTo(String.valueOf(12 * 60 * 60 * 1000));
    }

    @Test
    @DisplayName("só o perfil dev liga os atalhos de desenvolvimento")
    void soODevLigaOsAtalhos() throws IOException {
        Properties dev = carregar("application-dev.properties");

        assertThat(dev.getProperty("app.seguranca.segredos-efemeros-permitidos")).isEqualTo("true");
        assertThat(dev.getProperty("spring.docker.compose.enabled")).isEqualTo("true");
    }

    @Test
    @DisplayName("em produção o log sai em JSON; só o dev usa texto legível")
    void logEmJsonForaDoDev() throws IOException {
        assertThat(
                        carregar("application.properties")
                                .getProperty("logging.structured.format.console"))
                .isEqualTo("logstash");
        assertThat(
                        carregar("application-dev.properties")
                                .getProperty("logging.structured.format.console"))
                .isEmpty();
    }

    @Test
    @DisplayName("o readiness depende do banco e nenhum outro endpoint do Actuator é exposto")
    void saudeSoComReadinessDoBanco() throws IOException {
        Properties base = carregar("application.properties");

        assertThat(base.getProperty("management.endpoint.health.group.readiness.include"))
                .contains("db");
        assertThat(base.getProperty("management.endpoints.web.exposure.include"))
                .isEqualTo("health");
        assertThat(base.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
    }
}
