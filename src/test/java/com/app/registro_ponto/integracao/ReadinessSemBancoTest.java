package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;

/**
 * Um componente do readiness fora do ar (como o banco estaria): o deploy não manda tráfego (503) e
 * o liveness segue 200, para a plataforma não reiniciar a aplicação à toa. O banco real faz parte
 * do grupo (ver ConfiguracaoPadraoTest); aqui um indicador de teste faz o papel dele.
 */
@TestPropertySource(
        properties =
                "management.endpoint.health.group.readiness.include=readinessState,db,componenteDeTeste")
@Import(ReadinessSemBancoTest.ComponenteDeTeste.class)
class ReadinessSemBancoTest extends IntegracaoBase {

    static final AtomicBoolean NO_AR = new AtomicBoolean(true);

    @TestConfiguration
    static class ComponenteDeTeste {
        @Bean
        HealthIndicator componenteDeTeste() {
            return () ->
                    NO_AR.get()
                            ? Health.up().build()
                            : Health.down().withDetail("erro", "senha=segredo").build();
        }
    }

    @Test
    @DisplayName("componente fora do ar: readiness 503 sem vazar o motivo, liveness 200")
    void readinessCaiELivenessFica() throws Exception {
        try {
            NO_AR.set(false);

            MockHttpServletResponse readiness =
                    mvc.perform(get("/actuator/health/readiness")).andReturn().getResponse();
            MockHttpServletResponse liveness =
                    mvc.perform(get("/actuator/health/liveness")).andReturn().getResponse();

            assertThat(readiness.getStatus()).isEqualTo(503);
            assertThat(readiness.getContentAsString())
                    .isEqualTo("{\"status\":\"DOWN\"}")
                    .doesNotContain("segredo");
            assertThat(liveness.getStatus()).isEqualTo(200);
        } finally {
            NO_AR.set(true);
        }
    }
}
