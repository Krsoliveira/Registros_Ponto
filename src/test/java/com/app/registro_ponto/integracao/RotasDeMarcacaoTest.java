package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** CA-07: não existe rota para alterar ou apagar marcação, para nenhum perfil. */
class RotasDeMarcacaoTest extends IntegracaoBase {

    private static final List<String> CAMINHOS =
            List.of(
                    "/api/ponto/registros",
                    "/api/ponto/registros/1",
                    "/api/ponto/bater",
                    "/api/ponto/1",
                    "/api/registros/1",
                    "/api/registros-ponto/1");

    private static final List<Integer> SEM_ROTA = List.of(404, 405);

    private int status(MockHttpServletRequestBuilder requisicao, String token) throws Exception {
        return mvc.perform(
                        comToken(requisicao, token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"tipoMarcacao\":\"SAIDA_FINAL\"}"))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    @Test
    @DisplayName(
            "PUT, PATCH e DELETE nas rotas de marcação não existem para admin, RH e funcionário")
    void semRotaDeAlteracaoOuExclusao() throws Exception {
        for (Perfil perfil : Perfil.values()) {
            String token = entrar(criarUsuario(perfil));
            for (String caminho : CAMINHOS) {
                // O auditor é barrado antes, pela regra de escrita da cadeia de segurança (403).
                List<Integer> esperado = perfil == Perfil.AUDITOR ? List.of(403) : SEM_ROTA;
                assertThat(status(put(caminho), token))
                        .as("PUT %s como %s", caminho, perfil)
                        .isIn(esperado);
                assertThat(status(patch(caminho), token))
                        .as("PATCH %s como %s", caminho, perfil)
                        .isIn(esperado);
                assertThat(status(delete(caminho), token))
                        .as("DELETE %s como %s", caminho, perfil)
                        .isIn(esperado);
            }
        }
    }
}
