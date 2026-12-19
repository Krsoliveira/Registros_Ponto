package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Com a chave desligada (o padrão), a leitura para tratar não existe para ninguém. */
class MarcacoesParaTratarChaveDesligadaApiTest extends IntegracaoBase {

    @Test
    @DisplayName("chave desligada: a leitura dá 403 e o painel diz que o tratamento está desligado")
    void chaveDesligada() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(criarUsuario(Perfil.RH));

        int status =
                consultar(
                                token,
                                "/api/ponto/tratamentos/marcacoes?matricula="
                                        + alvo.getFuncionario().getMatricula())
                        .andReturn()
                        .getResponse()
                        .getStatus();
        String painel =
                consultar(token, "/api/ponto/tipos-disponiveis")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(status).isEqualTo(403);
        assertThat(painel).contains("\"tratamentoDeMarcacaoHabilitado\":false");
    }
}
