package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.observabilidade.FiltroDeRequisicao;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * #94: o log técnico não é lugar de dado pessoal. Roda os fluxos que tocam CPF, senha, token e
 * coordenada, captura tudo o que a aplicação escreveu e procura esses valores.
 */
@ExtendWith(OutputCaptureExtension.class)
class LogsSemDadoPessoalTest extends IntegracaoBase {

    private static final String SENHA_DIGITADA_ERRADA = "Senha-Errada-Que-Nao-Pode-Aparecer-7";
    private static final String SENHA_PROVISORIA = "Provisoria-Que-Nao-Pode-Aparecer-8";
    private static final String LOGIN_DIGITADO = "login-digitado-que-nao-pode-aparecer";

    @Test
    @DisplayName("CPF, senhas, token, login digitado e coordenada nunca chegam ao log")
    void logSemDadoPessoal(CapturedOutput saida) throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario admin = criarUsuario(Perfil.ADMIN, est);
        Usuario auditor = criarUsuario(Perfil.AUDITOR, est);
        Usuario funcionario = criarUsuario(Perfil.FUNCIONARIO, est);
        String cpf = funcionario.getFuncionario().getCpf();
        String cpfFormatado =
                "%s.%s.%s-%s"
                        .formatted(
                                cpf.substring(0, 3),
                                cpf.substring(3, 6),
                                cpf.substring(6, 9),
                                cpf.substring(9));

        // login falho com senha e login "sensíveis"
        mvc.perform(
                post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciais(LOGIN_DIGITADO, SENHA_DIGITADA_ERRADA)));
        mvc.perform(
                post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciais(funcionario.getLogin(), SENHA_DIGITADA_ERRADA)));

        // login certo (o token existe só na resposta)
        String tokenAdmin = entrar(admin);
        String tokenFuncionario = entrar(funcionario);
        String tokenAuditor = entrar(auditor);

        // cadastro com CPF e senha provisória
        String cpfNovo = CpfsDeTeste.proximo();
        int cadastro =
                enviar(
                                tokenAdmin,
                                "/api/funcionarios",
                                ("{\"matricula\":\"LOG%d\",\"nome\":\"Pessoa Log\",\"cpf\":\"%s\","
                                                + "\"estabelecimentoId\":%d,\"senha\":\"%s\"}")
                                        .formatted(
                                                System.nanoTime() % 100000,
                                                cpfNovo,
                                                est.getId(),
                                                SENHA_PROVISORIA))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(cadastro).isEqualTo(200);

        // marcação com coordenada e consulta do auditor (grava na trilha)
        enviar(
                tokenFuncionario,
                "/api/ponto/bater",
                "{\"tipoMarcacao\":\"ENTRADA\",\"nomeLocal\":\"Matriz\","
                        + "\"latitude\":-23.55052,\"longitude\":-46.63331}");
        LocalDate hoje = LocalDate.now();
        MockHttpServletResponse consulta =
                consultar(
                                tokenAuditor,
                                "/api/auditoria/marcacoes?matricula=%s&inicio=%s&fim=%s"
                                        .formatted(
                                                funcionario.getLogin(),
                                                hoje.minusDays(1),
                                                hoje.plusDays(1)))
                        .andReturn()
                        .getResponse();
        assertThat(consulta.getStatus()).isEqualTo(200);

        String log = saida.getAll();

        assertThat(log).as("o log não ficou vazio").contains("requisicao");
        assertThat(log)
                .doesNotContain(cpf)
                .doesNotContain(cpfFormatado)
                .doesNotContain(cpfNovo)
                .doesNotContain(SENHA)
                .doesNotContain(SENHA_DIGITADA_ERRADA)
                .doesNotContain(SENHA_PROVISORIA)
                .doesNotContain(LOGIN_DIGITADO)
                .doesNotContain(tokenAdmin)
                .doesNotContain(tokenFuncionario)
                .doesNotContain(tokenAuditor)
                .doesNotContain("-23.55052")
                .doesNotContain("-46.63331")
                .doesNotContain("Bearer ");
    }

    @Test
    @DisplayName(
            "o login falho vira evento LOGIN_FALHOU e a linha de acesso leva o id da requisição")
    void eventoDeLoginFalhoComIdDaRequisicao(CapturedOutput saida) throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse r =
                mvc.perform(
                                post("/api/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(credenciais(u.getLogin(), "errada-demais-1")))
                        .andReturn()
                        .getResponse();
        String id = r.getHeader(FiltroDeRequisicao.CABECALHO);

        assertThat(r.getStatus()).isEqualTo(401);
        String linhasDoId =
                saida.getAll()
                        .lines()
                        .filter(l -> l.contains(id))
                        .reduce("", (a, b) -> a + "\n" + b);
        assertThat(linhasDoId).contains("LOGIN_FALHOU").contains("requisicao").contains("401");
        // JSON válido por linha: aspas balanceadas e chaves nas pontas
        assertThat(linhasDoId.lines().filter(l -> !l.isBlank()))
                .allSatisfy(l -> assertThat(l).startsWith("{").endsWith("}"));
    }
}
