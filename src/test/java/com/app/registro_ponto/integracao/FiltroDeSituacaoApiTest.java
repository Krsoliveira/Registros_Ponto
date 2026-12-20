package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** #230: a lista de funcionários filtra por situação; sem o filtro, continua trazendo todos. */
class FiltroDeSituacaoApiTest extends IntegracaoBase {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("ativo=false traz só inativos, ativo=true só ativos, sem filtro todos")
    void filtraPorSituacao() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario inativo = criarUsuario(Perfil.FUNCIONARIO);
        alterar(token, "/api/funcionarios/" + inativo.getFuncionario().getId() + "/desativar");

        assertThat(situacoes(token, "&ativo=false")).containsOnly(false);
        assertThat(situacoes(token, "&ativo=true")).containsOnly(true);
        assertThat(situacoes(token, "")).contains(true, false);
    }

    private List<Boolean> situacoes(String token, String filtro) throws Exception {
        String corpo =
                consultar(token, "/api/funcionarios?tamanho=200" + filtro)
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<Boolean> situacoes = new ArrayList<>();
        for (JsonNode item : json.readTree(corpo)) {
            situacoes.add(item.get("ativo").asBoolean());
        }
        return situacoes;
    }
}
