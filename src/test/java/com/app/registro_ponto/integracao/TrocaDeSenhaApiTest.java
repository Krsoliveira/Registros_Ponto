package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/** #20: senha provisória, troca obrigatória e política de senha, com testes de abuso. */
@ExtendWith(OutputCaptureExtension.class)
class TrocaDeSenhaApiTest extends IntegracaoBase {

    private static final String NOVA = "cavalo-bateria-grampo";
    private static final String TROCA = "/api/auth/trocar-senha";
    private static final AtomicInteger FAIXA = new AtomicInteger(1);
    private static final Pattern SENHA_GERADA =
            Pattern.compile("\"senhaProvisoria\"\\s*:\\s*\"([^\"]+)\"");

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static String ipNovo() {
        int n = FAIXA.getAndIncrement();
        return "10.220." + (n / 250) + "." + (n % 250 + 1);
    }

    private Usuario provisorio(Perfil perfil) {
        Usuario u = criarUsuario(perfil);
        u.setSenhaProvisoria(true);
        return usuarios.save(u);
    }

    private static String troca(String atual, String nova) {
        return "{\"senhaAtual\":\"%s\",\"novaSenha\":\"%s\"}".formatted(atual, nova);
    }

    private ResultActions trocar(String token, String atual, String nova) throws Exception {
        return enviar(token, TROCA, troca(atual, nova));
    }

    private ResultActions trocarDeIp(String token, String ip, String atual, String nova)
            throws Exception {
        return mvc.perform(
                comToken(post(TROCA), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(troca(atual, nova))
                        .with(r -> {
                            r.setRemoteAddr(ip);
                            return r;
                        }));
    }

    private String loginComo(String login, String senha) throws Exception {
        return texto(enviar(null, "/api/auth/login", credenciais(login, senha)));
    }

    private String tokenDe(String respostaDeLogin) {
        Matcher m = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"").matcher(respostaDeLogin);
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    // ── a trava da senha provisória ────────────────────────────

    @Test
    @DisplayName("o login avisa que é preciso trocar a senha provisória, e só dela")
    void loginAvisa() throws Exception {
        Usuario novo = provisorio(Perfil.FUNCIONARIO);
        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);

        assertThat(loginComo(novo.getLogin(), SENHA)).contains("\"precisaTrocarSenha\":true");
        assertThat(loginComo(comum.getLogin(), SENHA)).contains("\"precisaTrocarSenha\":false");
    }

    @Test
    @DisplayName("com senha provisória nenhuma rota da API funciona além da troca")
    void provisoriaTravaAApi() throws Exception {
        for (Perfil perfil : Perfil.values()) {
            String token = entrar(provisorio(perfil));
            for (String rota :
                    new String[] {
                        "/api/ponto/registros",
                        "/api/ponto/tipos-disponiveis",
                        "/api/dashboard/funcionario",
                        "/api/dashboard/admin",
                        "/api/funcionarios",
                        "/api/estabelecimentos"
                    }) {
                MockHttpServletResponse r = consultar(token, rota).andReturn().getResponse();
                assertThat(r.getStatus()).as("GET %s como %s", rota, perfil).isEqualTo(403);
                assertThat(r.getContentAsString()).contains("SENHA_PROVISORIA");
            }
            assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(403);
        }
    }

    @Test
    @DisplayName("a troca funciona com senha provisória; depois o usuário usa a API normalmente")
    void trocaLiberaAApi() throws Exception {
        Usuario u = provisorio(Perfil.FUNCIONARIO);
        String provisorio = entrar(u);

        ResultActions resposta = trocar(provisorio, SENHA, NOVA);

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(texto(resposta)).contains("\"precisaTrocarSenha\":false");
        String novoToken = tokenDe(texto(resposta));
        assertThat(status(consultar(novoToken, "/api/ponto/registros"))).isEqualTo(200);
        assertThat(usuarios.findById(u.getId()).orElseThrow().isSenhaProvisoria()).isFalse();
    }

    @Test
    @DisplayName("depois da troca a senha antiga não entra mais e a nova entra")
    void senhaAntigaMorre() throws Exception {
        Usuario u = provisorio(Perfil.FUNCIONARIO);
        trocar(entrar(u), SENHA, NOVA);

        assertThat(loginComo(u.getLogin(), SENHA)).contains("incorretos");
        assertThat(loginComo(u.getLogin(), NOVA)).contains("\"token\"");
    }

    @Test
    @DisplayName("o token anterior à troca deixa de valer")
    void tokenAntigoCai() throws Exception {
        Usuario u = provisorio(Perfil.FUNCIONARIO);
        String antigo = entrar(u);
        // O iat do token tem precisão de segundo: garante que a troca cai em outro segundo.
        Thread.sleep(1100);

        assertThat(status(trocar(antigo, SENHA, NOVA))).isEqualTo(200);

        exigirNegado(consultar(antigo, "/api/ponto/registros"));
        exigirNegado(trocar(antigo, NOVA, "outra-senha-longa-1"));
    }

    // ── recusas da política ────────────────────────────────────

    @Test
    @DisplayName("senhas fracas, curtas, longas, iguais à matrícula ou à atual são recusadas")
    void politicaNaTroca() throws Exception {
        Usuario u = provisorio(Perfil.FUNCIONARIO);
        String token = entrar(u);

        String[] recusadas = {
            "curta123",
            "1234567890",
            "Senha12345",
            u.getLogin() + "0000",
            SENHA,
            "ç".repeat(37),
            "a".repeat(80),
            ""
        };
        for (String nova : recusadas) {
            // a mesma senha do login (matrícula) também cai no teste "igual ao login"
            assertThat(status(trocar(token, SENHA, nova))).as("nova=%s", nova).isEqualTo(400);
        }
        assertThat(status(trocar(token, SENHA, u.getLogin()))).isEqualTo(400);
        assertThat(usuarios.findById(u.getId()).orElseThrow().isSenhaProvisoria()).isTrue();
    }

    @Test
    @DisplayName("corpo sem campos é recusado, sem derrubar a aplicação")
    void corpoIncompleto() throws Exception {
        String token = entrar(provisorio(Perfil.FUNCIONARIO));

        assertThat(status(enviar(token, TROCA, "{}"))).isEqualTo(400);
        assertThat(status(enviar(token, TROCA, "{\"novaSenha\":\"" + NOVA + "\"}"))).isEqualTo(400);
    }

    @Test
    @DisplayName("senha atual errada é recusada com 400 (não 401, que desloga o front)")
    void senhaAtualErrada() throws Exception {
        String token = entrar(provisorio(Perfil.FUNCIONARIO));

        ResultActions r = trocar(token, "errada-errada-1", NOVA);

        assertThat(status(r)).isEqualTo(400);
        assertThat(texto(r)).contains("Senha atual incorreta");
    }

    @Test
    @DisplayName("adivinhar a senha atual na troca conta no limite de tentativas")
    void adivinharNaTrocaEBloqueado() throws Exception {
        String token = entrar(provisorio(Perfil.FUNCIONARIO));
        String ip = ipNovo();
        for (int i = 0; i < 5; i++) {
            assertThat(status(trocarDeIp(token, ip, "chute-errado-" + i, NOVA))).isEqualTo(400);
        }

        assertThat(status(trocarDeIp(token, ip, SENHA, NOVA))).isEqualTo(429);
    }

    @Test
    @DisplayName("anônimo não troca senha de ninguém")
    void anonimoNaoTroca() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        exigirNegado(trocar(null, SENHA, NOVA));
        assertThat(loginComo(u.getLogin(), SENHA)).contains("\"token\"");
    }

    // ── cadastro e redefinição ─────────────────────────────────

    @Test
    @DisplayName("cadastro sem senha gera uma provisória, mostrada só nessa resposta")
    void cadastroGeraSenha(CapturedOutput saida) throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = "NV" + System.nanoTime();
        String corpo =
                "{\"matricula\":\"%s\",\"nome\":\"Nova Pessoa\",\"cpf\":\"%s\"}"
                        .formatted(matricula, CpfsDeTeste.proximo());

        ResultActions criado = enviar(rh, "/api/funcionarios", corpo);

        assertThat(status(criado)).isEqualTo(200);
        Matcher m = SENHA_GERADA.matcher(texto(criado));
        assertThat(m.find()).as("a resposta traz a senha provisória").isTrue();
        String gerada = m.group(1);
        assertThat(gerada).isNotEqualTo(matricula).hasSize(12);

        // entra com ela, e é obrigada a trocar
        assertThat(loginComo(matricula, gerada)).contains("\"precisaTrocarSenha\":true");

        // nunca mais aparece: nem na listagem, nem na busca, nem no log
        String lista = texto(consultar(rh, "/api/funcionarios"));
        assertThat(lista).doesNotContain("senhaProvisoria").doesNotContain(gerada);
        assertThat(saida.getAll()).doesNotContain(gerada);
    }

    @Test
    @DisplayName("senha igual à matrícula no cadastro é recusada e nada é gravado")
    void cadastroComMatriculaComoSenha() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = "MS" + System.nanoTime();
        String corpo =
                "{\"matricula\":\"%s\",\"nome\":\"Sem Senha Forte\",\"cpf\":\"%s\",\"senha\":\"%s\"}"
                        .formatted(matricula, CpfsDeTeste.proximo(), matricula);

        assertThat(status(enviar(rh, "/api/funcionarios", corpo))).isEqualTo(400);
        assertThat(funcionarios.existsByMatricula(matricula)).isFalse();
    }

    @Test
    @DisplayName("senha escolhida pelo RH não é devolvida, mas também é provisória")
    void senhaDoRhNaoVolta() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = "SR" + System.nanoTime();
        String corpo =
                "{\"matricula\":\"%s\",\"nome\":\"Com Senha\",\"cpf\":\"%s\",\"senha\":\"%s\"}"
                        .formatted(matricula, CpfsDeTeste.proximo(), "senha-do-rh-1234");

        ResultActions criado = enviar(rh, "/api/funcionarios", corpo);

        assertThat(status(criado)).isEqualTo(200);
        assertThat(texto(criado)).doesNotContain("senhaProvisoria").doesNotContain("senha-do-rh");
        assertThat(loginComo(matricula, "senha-do-rh-1234"))
                .contains("\"precisaTrocarSenha\":true");
    }

    @Test
    @DisplayName("redefinir a senha pelo RH torna a nova provisória e derruba os tokens do usuário")
    void redefinicaoDerrubaEForca() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String tokenDoAlvo = entrar(alvo);
        String rh = entrar(criarUsuario(Perfil.RH));
        Thread.sleep(1100);

        ResultActions r =
                alterar(
                        rh,
                        "/api/funcionarios/" + alvo.getFuncionario().getId() + "/senha",
                        "{\"novaSenha\":\"redefinida-pelo-rh-9\"}");

        assertThat(status(r)).isEqualTo(200);
        exigirNegado(consultar(tokenDoAlvo, "/api/ponto/registros"));
        assertThat(loginComo(alvo.getLogin(), "redefinida-pelo-rh-9"))
                .contains("\"precisaTrocarSenha\":true");
    }

    @Test
    @DisplayName("redefinição com senha fraca ou igual à matrícula é recusada")
    void redefinicaoFraca() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));
        String caminho = "/api/funcionarios/" + alvo.getFuncionario().getId() + "/senha";

        assertThat(status(alterar(rh, caminho, "{\"novaSenha\":\"curta\"}"))).isEqualTo(400);
        assertThat(status(alterar(rh, caminho, "{\"novaSenha\":\"1234567890\"}"))).isEqualTo(400);
        assertThat(loginComo(alvo.getLogin(), SENHA)).contains("\"token\"");
    }

    @Test
    @DisplayName("RH não redefine a senha de um administrador")
    void rhNaoRedefineAdmin() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String rh = entrar(criarUsuario(Perfil.RH));

        ResultActions r =
                alterar(
                        rh,
                        "/api/funcionarios/" + admin.getFuncionario().getId() + "/senha",
                        "{\"novaSenha\":\"tomando-a-conta-1\"}");

        assertThat(status(r)).isEqualTo(403);
        assertThat(loginComo(admin.getLogin(), SENHA)).contains("\"token\"");
    }

    @Test
    @DisplayName("login com senha enorme não derruba a aplicação")
    void loginComSenhaEnorme() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        int status =
                status(
                        enviar(
                                null,
                                "/api/auth/login",
                                credenciais(u.getLogin(), "x".repeat(5000))));

        assertThat(status).isIn(400, 401);
    }
}
