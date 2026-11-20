package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Um funcionário nunca enxerga nem altera os dados de outro. */
class IsolamentoEntreFuncionariosTest extends IntegracaoBase {

    private static final String COMPENSACAO =
            "{\"motivo\":\"Consulta\",\"horasCompensadas\":2.0,\"tipo\":\"CHEGAR_TARDE\","
                    + "\"dataCompensacao\":\"15/03/2026\"}";

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String corpo(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("a lista de registros mostra só as marcações do próprio usuário")
    void listaDeRegistrosIsolada() throws Exception {
        String tokenA = entrar(criarUsuario(Perfil.FUNCIONARIO));
        String tokenB = entrar(criarUsuario(Perfil.FUNCIONARIO));
        baterPonto(tokenA, "ENTRADA");

        assertThat(corpo(consultar(tokenA, "/api/ponto/registros"))).contains("ENTRADA");
        assertThat(corpo(consultar(tokenB, "/api/ponto/registros"))).isEqualTo("[]");
    }

    @Test
    @DisplayName("a marcação sempre vale para o dono do token")
    void marcacaoVaiParaODonoDoToken() throws Exception {
        String tokenA = entrar(criarUsuario(Perfil.FUNCIONARIO));
        String tokenB = entrar(criarUsuario(Perfil.FUNCIONARIO));

        baterPonto(tokenB, "ENTRADA");

        assertThat(corpo(consultar(tokenA, "/api/ponto/tipos-disponiveis"))).contains("ENTRADA");
        assertThat(corpo(consultar(tokenB, "/api/ponto/tipos-disponiveis")))
                .doesNotContain("\"ENTRADA\"");
    }

    @Test
    @DisplayName("funcionário que informa a matrícula de outro recebe o próprio resumo")
    void resumoIgnoraAMatriculaDeOutro() throws Exception {
        Usuario a = criarUsuario(Perfil.FUNCIONARIO);
        Usuario b = criarUsuario(Perfil.FUNCIONARIO);
        String tokenB = entrar(b);

        String resumo = corpo(consultar(tokenB, "/api/ponto/resumo?matricula=" + a.getLogin()));

        assertThat(resumo).contains(b.getFuncionario().getNome());
        assertThat(resumo).doesNotContain(a.getFuncionario().getNome());
    }

    @Test
    @DisplayName("RH também recebe só o próprio resumo")
    void rhNaoConsultaResumoDeOutro() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Usuario rh = criarUsuario(Perfil.RH);

        String resumo =
                corpo(consultar(entrar(rh), "/api/ponto/resumo?matricula=" + alvo.getLogin()));

        assertThat(resumo).contains(rh.getFuncionario().getNome());
        assertThat(resumo).doesNotContain(alvo.getFuncionario().getNome());
    }

    @Test
    @DisplayName("o administrador consulta o resumo de qualquer matrícula, mas precisa informá-la")
    void administradorConsultaQualquerMatricula() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(corpo(consultar(admin, "/api/ponto/resumo?matricula=" + alvo.getLogin())))
                .contains(alvo.getFuncionario().getNome());
        assertThat(status(consultar(admin, "/api/ponto/resumo"))).isEqualTo(400);
    }

    @Test
    @DisplayName("a compensação registrada por um funcionário não aparece para outro")
    void compensacaoIsolada() throws Exception {
        Usuario a = criarUsuario(Perfil.FUNCIONARIO);
        Usuario b = criarUsuario(Perfil.FUNCIONARIO);
        String tokenA = entrar(a);
        String tokenB = entrar(b);
        baterPonto(tokenA, "ENTRADA");
        baterPonto(tokenB, "ENTRADA");

        assertThat(status(enviar(tokenB, "/api/banco-horas/compensacao", COMPENSACAO)))
                .isEqualTo(200);

        assertThat(corpo(consultar(tokenA, "/api/banco-horas")))
                .contains("\"totalCompensado\":0.0");
        assertThat(corpo(consultar(tokenB, "/api/banco-horas")))
                .contains("\"totalCompensado\":2.0");
    }
}
