package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** Sem a chave, que é o padrão, ninguém trata marcação. */
class TratamentoRecusadoTest extends IntegracaoBase {

    @Autowired private DataSource fonte;

    @Test
    @DisplayName("com a chave desligada o RH recebe 403 e nada é gravado")
    void chaveDesligada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 1, "08:00");
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ?",
                        Long.class,
                        alvo.getFuncionario().getId());
        String corpo =
                ("{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],"
                                + "\"motivo\":\"Marcou o tipo errado\"}")
                        .formatted(alvo.getFuncionario().getMatricula(), id);

        int status =
                enviar(entrar(criarUsuario(Perfil.RH)), "/api/ponto/tratamentos", corpo)
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(403);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM desconsideracao_marcacao WHERE funcionario_id = ?",
                                Long.class,
                                alvo.getFuncionario().getId()))
                .isZero();
    }
}
