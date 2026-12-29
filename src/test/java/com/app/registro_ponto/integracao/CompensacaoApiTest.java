package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Entrada que o banco não aceita volta como 400, e não como erro interno. */
class CompensacaoApiTest extends IntegracaoBase {

    private int compensar(String token, String motivo, String data) throws Exception {
        String corpo =
                "{\"motivo\":\"%s\",\"horasCompensadas\":1.0,\"tipo\":\"SAIR_CEDO\","
                                .formatted(motivo)
                        + "\"dataCompensacao\":\"%s\"}".formatted(data);
        return enviar(token, "/api/banco-horas/compensacao", corpo)
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    @DisplayName("motivo de até 255 caracteres é aceito")
    void motivoNoLimite() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(compensar(token, "a".repeat(255), "15/03/2026")).isEqualTo(200);
        assertThat(compensar(token, "\\uD83D\\uDE00".repeat(255), "2026-03-15")).isEqualTo(200);
    }

    @Test
    @DisplayName("motivo longo demais ou com caractere de controle é recusado")
    void motivoInvalido() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(compensar(token, "a".repeat(256), "15/03/2026")).isEqualTo(400);
        assertThat(compensar(token, "Consulta\\u0000", "15/03/2026")).isEqualTo(400);
    }

    @Test
    @DisplayName("data fora do intervalo aceito é recusada")
    void dataForaDoIntervalo() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(compensar(token, "Consulta", "+999999999-12-31")).isEqualTo(400);
        assertThat(compensar(token, "Consulta", "-999999999-01-01")).isEqualTo(400);
        assertThat(compensar(token, "Consulta", "0001-01-01")).isEqualTo(200);
        assertThat(compensar(token, "Consulta", "9999-12-31")).isEqualTo(200);
        assertThat(consultar(token, "/api/banco-horas").andReturn().getResponse().getStatus())
                .isEqualTo(200);
    }
}
