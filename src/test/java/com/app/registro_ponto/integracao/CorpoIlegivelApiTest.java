package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/** Erro de quem chama é 400 com texto fixo, e não vira erro de sistema (500) nem alerta no log. */
@ExtendWith(OutputCaptureExtension.class)
class CorpoIlegivelApiTest extends IntegracaoBase {

    private static final String MENSAGEM_CORPO = "Corpo da requisição inválido.";
    private static final String MENSAGEM_PARAMETRO = "Parâmetro da requisição inválido.";
    private static final String VALOR_ENVIADO = "valor-que-nao-pode-voltar";

    private static MockHttpServletResponse resposta(ResultActions acao) throws Exception {
        return acao.andReturn().getResponse();
    }

    @Test
    @DisplayName("JSON truncado, corpo vazio e campo de tipo errado no login dão 400")
    void corpoIlegivelNoLogin(CapturedOutput saida) throws Exception {
        String[] corpos = {
            "{\"login\":", "", "{\"login\":[1,2],\"senha\":\"" + VALOR_ENVIADO + "\"}",
        };
        for (String corpo : corpos) {
            MockHttpServletResponse r = resposta(enviar(null, "/api/auth/login", corpo));

            assertThat(r.getStatus()).as("corpo [%s]", corpo).isEqualTo(400);
            assertThat(r.getContentAsString()).isEqualTo(MENSAGEM_CORPO);
        }
        assertThat(saida.getAll()).doesNotContain(VALOR_ENVIADO);
    }

    @Test
    @DisplayName("id não numérico no caminho dá 400, sem repetir o valor enviado")
    void parametroDeCaminhoInvalido(CapturedOutput saida) throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN, criarEstabelecimento()));

        MockHttpServletResponse r =
                resposta(consultar(token, "/api/funcionarios/" + VALOR_ENVIADO));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString())
                .isEqualTo(MENSAGEM_PARAMETRO)
                .doesNotContain(VALOR_ENVIADO);
        assertThat(saida.getAll()).doesNotContain("Erro inesperado ao processar a requisição");
    }
}
