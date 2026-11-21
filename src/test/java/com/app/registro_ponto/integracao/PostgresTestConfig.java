package com.app.registro_ponto.integracao;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Um único contêiner PostgreSQL para toda a suíte de integração. Como o contexto do Spring fica em
 * cache entre as classes, o contêiner também é criado uma vez só (um por classe deixava o Surefire
 * esperando os pools de conexão no fim da JVM).
 *
 * <p>Dois papéis, como em produção: a aplicação conecta com o papel restrito (só INSERT e SELECT
 * nas marcações) e o Flyway com o dono, que é o usuário do contêiner.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfig {

    private static final DockerImageName IMAGEM = DockerImageName.parse("postgres:17-alpine");
    private static final String PAPEL_DA_APLICACAO = "registro_ponto_app";
    private static final String SENHA_DO_PAPEL = "senha-so-do-conteiner-de-teste";

    /** Origem liberada de CORS na suíte de integração (os testes de CORS a usam). */
    static final String ORIGEM_PERMITIDA = "https://app.exemplo.com";

    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGEM).withInitScript("db/teste/papel-da-aplicacao.sql");
    }

    @Bean
    DynamicPropertyRegistrar propriedadesDoBanco(PostgreSQLContainer postgres) {
        return registro -> {
            registro.add("spring.datasource.url", postgres::getJdbcUrl);
            registro.add("spring.datasource.username", () -> PAPEL_DA_APLICACAO);
            registro.add("spring.datasource.password", () -> SENHA_DO_PAPEL);
            registro.add("spring.flyway.url", postgres::getJdbcUrl);
            registro.add("spring.flyway.user", postgres::getUsername);
            registro.add("spring.flyway.password", postgres::getPassword);
            registro.add("app.cors.origens-permitidas", () -> ORIGEM_PERMITIDA);
            // Estatísticas do Hibernate: os testes de N+1 contam os comandos SQL de cada listagem.
            registro.add("spring.jpa.properties.hibernate.generate_statistics", () -> "true");
        };
    }

    @Bean
    ConexaoDoDono conexaoDoDono(PostgreSQLContainer postgres) {
        return new ConexaoDoDono(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }
}
