package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler tratador = new GlobalExceptionHandler();

    @Test
    @DisplayName("erro inesperado responde 500 genérico e fica registrado no log")
    void erroInesperadoVaiParaOLog(CapturedOutput saida) {
        ResponseEntity<String> resposta =
                tratador.handleGeneric(new IllegalStateException("falha simulada de sistema"));

        assertThat(resposta.getStatusCode().value()).isEqualTo(500);
        assertThat(resposta.getBody()).isEqualTo("Erro interno do servidor.");
        assertThat(saida.getOut())
                .contains("IllegalStateException")
                .contains("falha simulada de sistema");
    }

    @Test
    @DisplayName("método HTTP sem rota responde 405, não 500")
    void metodoNaoPermitido() {
        ResponseEntity<String> resposta =
                tratador.handleMetodoNaoPermitido(
                        new HttpRequestMethodNotSupportedException("PUT"));

        assertThat(resposta.getStatusCode().value()).isEqualTo(405);
    }

    @Test
    @DisplayName("rota inexistente responde 404, não 500")
    void rotaInexistente() {
        ResponseEntity<String> resposta =
                tratador.handleRotaInexistente(
                        new NoResourceFoundException(
                                HttpMethod.PUT, "/api/ponto/registros/1", "api/ponto/registros/1"));

        assertThat(resposta.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @DisplayName("o corpo do 500 não expõe o detalhe interno do erro")
    void respostaNaoVazaDetalhe() {
        ResponseEntity<String> resposta =
                tratador.handleGeneric(new IllegalStateException("senha=segredo no banco"));

        assertThat(resposta.getBody()).doesNotContain("segredo");
    }
}
