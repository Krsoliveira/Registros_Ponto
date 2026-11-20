package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** O dia de trabalho completo pela API, contra o banco real. */
class FluxoDePontoTest extends IntegracaoBase {

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String corpo(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("dia completo: entrada, intervalo, retorno e saída; depois o turno encerra")
    void diaCompleto() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(200);
        assertThat(status(baterPonto(token, "SAIDA_INTERVALO"))).isEqualTo(200);
        assertThat(status(baterPonto(token, "RETORNO_INTERVALO"))).isEqualTo(200);
        assertThat(status(baterPonto(token, "SAIDA_FINAL"))).isEqualTo(200);

        String tipos = corpo(consultar(token, "/api/ponto/tipos-disponiveis"));
        assertThat(tipos).contains("\"turnoEncerrado\":true");
        String lista = corpo(consultar(token, "/api/ponto/registros"));
        assertThat(lista)
                .contains("ENTRADA", "SAIDA_INTERVALO", "RETORNO_INTERVALO", "SAIDA_FINAL");
    }

    @Test
    @DisplayName("marcação fora da sequência é recusada e não grava")
    void foraDaSequencia() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(status(baterPonto(token, "SAIDA_FINAL"))).isEqualTo(400);
        assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(200);
        assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(400);
        assertThat(status(baterPonto(token, "RETORNO_INTERVALO"))).isEqualTo(400);

        String lista = corpo(consultar(token, "/api/ponto/registros"));
        assertThat(lista.split("\"tipoMarcacao\"", -1).length - 1).isEqualTo(1);
    }

    @Test
    @DisplayName("tipo de marcação inventado é recusado")
    void tipoInventado() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(status(baterPonto(token, "ALMOCO"))).isEqualTo(400);
    }

    @Test
    @DisplayName("depois do turno encerrado nenhuma nova marcação é aceita")
    void aposEncerrar() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));
        baterPonto(token, "ENTRADA");
        baterPonto(token, "SAIDA_FINAL");

        assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(400);
    }

    @Test
    @DisplayName("quem está no banco de horas vê o saldo calculado a partir do primeiro ponto")
    void bancoDeHoras() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);
        baterPonto(token, "ENTRADA");

        ResultActions resposta = consultar(token, "/api/banco-horas");

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(corpo(resposta)).contains("saldo", "totalEsperado");
    }
}
