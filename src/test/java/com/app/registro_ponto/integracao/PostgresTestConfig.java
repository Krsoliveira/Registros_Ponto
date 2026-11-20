package com.app.registro_ponto.integracao;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Um único contêiner PostgreSQL para toda a suíte de integração. Como o contexto do Spring fica em
 * cache entre as classes, o contêiner também é criado uma vez só (um por classe deixava o Surefire
 * esperando os pools de conexão no fim da JVM).
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfig {

    private static final DockerImageName IMAGEM = DockerImageName.parse("postgres:17-alpine");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGEM);
    }
}
