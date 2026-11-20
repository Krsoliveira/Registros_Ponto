package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** O schema vem só das migrações do Flyway, e o Hibernate apenas confere o mapeamento. */
class SchemaFlywayTest extends IntegracaoBase {

    @Autowired private Flyway flyway;
    @Autowired private Environment ambiente;
    @Autowired private DataSource dataSource;

    @Test
    @DisplayName("todas as migrações estão aplicadas e nenhuma ficou pendente")
    void migracoesAplicadas() {
        assertThat(flyway.info().applied()).isNotEmpty();
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    @DisplayName("nenhuma migração aplicada foi editada depois (checksum confere)")
    void migracoesNaoEditadas() {
        flyway.validate();
    }

    @Test
    @DisplayName("o Hibernate só valida o schema, nunca o altera")
    void hibernateSoValida() {
        assertThat(ambiente.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    @Test
    @DisplayName("os índices das chaves estrangeiras existem")
    void indicesDasChavesEstrangeiras() {
        Integer indices =
                new JdbcTemplate(dataSource)
                        .queryForObject(
                                "SELECT COUNT(*) FROM pg_indexes WHERE schemaname = 'public' "
                                        + "AND indexname LIKE 'ix\\_%'",
                                Integer.class);

        assertThat(indices).isGreaterThanOrEqualTo(5);
    }
}
