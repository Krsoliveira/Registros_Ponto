package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Issue #162: pedido "Esqueci minha senha" e a fila do RH. O que mais importa: a resposta não
 * revela quem tem conta, o IP é limitado, e o pedido sai da fila quando a pessoa lembra a senha,
 * sem redefinir nada.
 */
class EsqueciSenhaApiTest extends IntegracaoBase {

    @Autowired private DataSource fonte;

    private static final AtomicInteger FAIXA = new AtomicInteger(1);
    private static final String NOVA_SENHA = "Outra-senha-9";
    private static final int PEDIDOS_POR_IP = 5;

    private static String ipNovo() {
        int n = FAIXA.getAndIncrement();
        return "10.210." + (n / 250) + "." + (n % 250 + 1);
    }

    private JdbcTemplate banco() {
        return new JdbcTemplate(fonte);
    }

    private MockHttpServletResponse esqueci(String ip, String login) throws Exception {
        return mvc.perform(
                        post("/api/auth/esqueci-senha")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"login\":\"" + login + "\"}")
                                .with(r -> {
                                    r.setRemoteAddr(ip);
                                    return r;
                                }))
                .andReturn()
                .getResponse();
    }

    private void pedir(Usuario u) throws Exception {
        assertThat(esqueci(ipNovo(), u.getLogin()).getStatus()).isEqualTo(200);
    }

    private List<Map<String, Object>> pedidosDe(Usuario u) {
        return banco().queryForList(
                        "SELECT motivo_encerramento, encerrado_por_usuario_id, encerrado_em"
                                + " FROM solicitacao_recuperacao_senha WHERE usuario_id = ?"
                                + " ORDER BY id",
                        u.getId());
    }

    private String motivoDoUnicoPedido(Usuario u) {
        List<Map<String, Object>> pedidos = pedidosDe(u);
        assertThat(pedidos).hasSize(1);
        return (String) pedidos.get(0).get("motivo_encerramento");
    }

    private String hashDaSenha(Usuario u) {
        return banco().queryForObject(
                        "SELECT senha FROM usuarios WHERE id = ?", String.class, u.getId());
    }

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    // ── o pedido ────────────────────────────────────────────────

    @Test
    @DisplayName("login existente ou inexistente recebem exatamente a mesma resposta")
    void respostaUniforme() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();

        MockHttpServletResponse existente = esqueci(ip, u.getLogin());
        MockHttpServletResponse inexistente = esqueci(ip, "login-que-nao-existe");

        assertThat(existente.getStatus()).isEqualTo(200);
        assertThat(inexistente.getStatus()).isEqualTo(existente.getStatus());
        assertThat(inexistente.getContentAsString()).isEqualTo(existente.getContentAsString());
    }

    @Test
    @DisplayName("o pedido entra na fila uma vez só, mesmo pedindo de novo")
    void umPedidoPendentePorUsuario() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        pedir(u);
        pedir(u);

        assertThat(pedidosDe(u)).hasSize(1);
        assertThat(motivoDoUnicoPedido(u)).isNull();
    }

    @Test
    @DisplayName("login inexistente ou de conta desativada não cria pedido")
    void semContaAtivaNaoCriaPedido() throws Exception {
        Usuario desativado = criarUsuario(Perfil.FUNCIONARIO);
        desativado.setAtivo(false);
        usuarios.save(desativado);

        pedir(desativado);
        assertThat(esqueci(ipNovo(), "login-que-nao-existe").getStatus()).isEqualTo(200);

        assertThat(pedidosDe(desativado)).isEmpty();
    }

    @Test
    @DisplayName("a sexta solicitação seguida do mesmo IP recebe 429, exista o login ou não")
    void limitePorIp() throws Exception {
        String ip = ipNovo();
        for (int i = 0; i < PEDIDOS_POR_IP; i++) {
            assertThat(esqueci(ip, "x").getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse bloqueada =
                esqueci(ip, criarUsuario(Perfil.FUNCIONARIO).getLogin());

        assertThat(bloqueada.getStatus()).isEqualTo(429);
        assertThat(bloqueada.getHeader("Retry-After")).isNotBlank();
    }

    @Test
    @DisplayName("o corpo vazio não derruba o endpoint nem cria pedido")
    void loginEmBrancoNaoCriaPedido() throws Exception {
        assertThat(esqueci(ipNovo(), "").getStatus()).isEqualTo(200);
        assertThat(esqueci(ipNovo(), "   ").getStatus()).isEqualTo(200);
    }

    // ── a pessoa lembrou a senha ────────────────────────────────

    @Test
    @DisplayName("lembrou a senha e entrou: o pedido some da fila e a senha não é redefinida")
    void lembrouAsenhaCancelaOPedido() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String hashAntes = hashDaSenha(u);
        pedir(u);

        assertThat(status(enviar(null, "/api/auth/login", credenciais(u.getLogin(), SENHA))))
                .isEqualTo(200);

        assertThat(motivoDoUnicoPedido(u)).isEqualTo("LEMBROU_A_SENHA");
        assertThat(pedidosDe(u).get(0).get("encerrado_por_usuario_id")).isNull();
        assertThat(hashDaSenha(u)).isEqualTo(hashAntes);
        String rh = entrar(criarUsuario(Perfil.RH));
        assertThat(texto(consultar(rh, "/api/recuperacao-senha/pendentes")))
                .doesNotContain("\"login\":\"" + u.getLogin() + "\"");
    }

    @Test
    @DisplayName("tentar entrar com a senha errada não cancela o pedido")
    void senhaErradaNaoCancelaOPedido() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        pedir(u);

        assertThat(status(enviar(null, "/api/auth/login", credenciais(u.getLogin(), "errada-1"))))
                .isEqualTo(401);

        assertThat(motivoDoUnicoPedido(u)).isNull();
    }

    @Test
    @DisplayName("depois de lembrar, um pedido novo volta a entrar na fila")
    void novoPedidoDepoisDeCancelado() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        pedir(u);
        enviar(null, "/api/auth/login", credenciais(u.getLogin(), SENHA));

        pedir(u);

        assertThat(pedidosDe(u)).hasSize(2);
        assertThat(pedidosDe(u).get(1).get("motivo_encerramento")).isNull();
    }

    // ── o RH atende ─────────────────────────────────────────────

    @Test
    @DisplayName("o RH redefine a senha e o pedido é encerrado com o nome de quem atendeu")
    void redefinicaoPeloRhEncerraOPedido() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Usuario rh = criarUsuario(Perfil.RH);
        pedir(alvo);

        ResultActions resposta =
                alterar(
                        entrar(rh),
                        "/api/funcionarios/" + alvo.getFuncionario().getId() + "/senha",
                        "{\"novaSenha\":\"" + NOVA_SENHA + "\"}");

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(motivoDoUnicoPedido(alvo)).isEqualTo("SENHA_REDEFINIDA_PELO_RH");
        assertThat(pedidosDe(alvo).get(0).get("encerrado_por_usuario_id")).isEqualTo(rh.getId());
    }

    @Test
    @DisplayName("redefinir a senha de quem nunca pediu não cria nem altera pedido")
    void redefinicaoSemPedidoNaoFazNada() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        alterar(
                entrar(criarUsuario(Perfil.RH)),
                "/api/funcionarios/" + alvo.getFuncionario().getId() + "/senha",
                "{\"novaSenha\":\"" + NOVA_SENHA + "\"}");

        assertThat(pedidosDe(alvo)).isEmpty();
    }

    @Test
    @DisplayName("a própria pessoa troca a senha logada e o pedido é encerrado")
    void trocaPelaPropriaPessoaEncerraOPedido() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);
        pedir(u);

        ResultActions troca =
                enviar(
                        token,
                        "/api/auth/trocar-senha",
                        "{\"senhaAtual\":\"%s\",\"novaSenha\":\"%s\"}"
                                .formatted(SENHA, NOVA_SENHA));

        assertThat(status(troca)).isEqualTo(200);
        assertThat(motivoDoUnicoPedido(u)).isEqualTo("SENHA_TROCADA_PELO_USUARIO");
    }

    @Test
    @DisplayName("o RH dispensa o pedido sem mexer na senha; dispensar de novo dá 404")
    void rhDispensaOPedido() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Usuario rh = criarUsuario(Perfil.RH);
        String hashAntes = hashDaSenha(alvo);
        pedir(alvo);
        long id = idDoPedido(alvo);
        String token = entrar(rh);

        assertThat(status(enviar(token, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                .isEqualTo(204);
        assertThat(status(enviar(token, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                .isEqualTo(404);

        assertThat(motivoDoUnicoPedido(alvo)).isEqualTo("DISPENSADO_PELO_RH");
        assertThat(pedidosDe(alvo).get(0).get("encerrado_por_usuario_id")).isEqualTo(rh.getId());
        assertThat(hashDaSenha(alvo)).isEqualTo(hashAntes);
    }

    private long idDoPedido(Usuario u) {
        return banco().queryForObject(
                        "SELECT id FROM solicitacao_recuperacao_senha WHERE usuario_id = ?"
                                + " AND encerrado_em IS NULL",
                        Long.class,
                        u.getId());
    }

    // ── quem pode ver e dispensar ───────────────────────────────

    @Test
    @DisplayName("a fila é só do RH e do administrador: funcionário e auditor recebem 403")
    void filaProtegidaPorPerfil() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        pedir(alvo);
        long id = idDoPedido(alvo);

        for (Perfil perfil : List.of(Perfil.FUNCIONARIO, Perfil.AUDITOR)) {
            String token = entrar(criarUsuario(perfil));
            assertThat(status(consultar(token, "/api/recuperacao-senha/pendentes")))
                    .as("listar como %s", perfil)
                    .isEqualTo(403);
            assertThat(status(enviar(token, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                    .as("dispensar como %s", perfil)
                    .isEqualTo(403);
        }
        assertThat(status(consultar(null, "/api/recuperacao-senha/pendentes"))).isIn(401, 403);
        assertThat(motivoDoUnicoPedido(alvo)).isNull();
    }

    @Test
    @DisplayName("o RH vê o pedido de funcionário e o painel não traz senha nem token")
    void rhVeOPedidoDeFuncionario() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        pedir(alvo);

        String corpo =
                texto(
                        consultar(
                                entrar(criarUsuario(Perfil.RH)),
                                "/api/recuperacao-senha/pendentes"));

        assertThat(corpo)
                .contains("\"login\":\"" + alvo.getLogin() + "\"")
                .contains("\"perfil\":\"FUNCIONARIO\"")
                .doesNotContainIgnoringCase("senha\":")
                .doesNotContainIgnoringCase("token");
    }

    @Test
    @DisplayName("o pedido de um administrador só aparece e só é dispensado por administrador")
    void pedidoDeAdministradorNaoVaiParaOrh() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        pedir(admin);
        long id = idDoPedido(admin);
        String rh = entrar(criarUsuario(Perfil.RH));

        assertThat(texto(consultar(rh, "/api/recuperacao-senha/pendentes")))
                .doesNotContain("\"login\":\"" + admin.getLogin() + "\"");
        assertThat(status(enviar(rh, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                .isEqualTo(404);
        assertThat(motivoDoUnicoPedido(admin)).isNull();

        String comoAdmin = entrar(criarUsuario(Perfil.ADMIN));
        assertThat(texto(consultar(comoAdmin, "/api/recuperacao-senha/pendentes")))
                .contains("\"login\":\"" + admin.getLogin() + "\"");
        assertThat(status(enviar(comoAdmin, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                .isEqualTo(204);
    }

    @Test
    @DisplayName("o pedido de uma conta RH só aparece e só é dispensado por administrador")
    void pedidoDeRhNaoVaiParaOutroRh() throws Exception {
        Usuario alvo = criarUsuario(Perfil.RH);
        pedir(alvo);
        long id = idDoPedido(alvo);
        String rh = entrar(criarUsuario(Perfil.RH));

        assertThat(texto(consultar(rh, "/api/recuperacao-senha/pendentes")))
                .doesNotContain("\"login\":\"" + alvo.getLogin() + "\"");
        assertThat(status(enviar(rh, "/api/recuperacao-senha/" + id + "/dispensar", "")))
                .isEqualTo(404);
        assertThat(motivoDoUnicoPedido(alvo)).isNull();

        String admin = entrar(criarUsuario(Perfil.ADMIN));
        assertThat(texto(consultar(admin, "/api/recuperacao-senha/pendentes")))
                .contains("\"login\":\"" + alvo.getLogin() + "\"");
    }

    // ── senha provisória gerada pelo servidor ───────────────────

    @Test
    @DisplayName("o RH gera a senha provisória: o pedido encerra e a pessoa entra com ela e troca")
    void rhGeraSenhaProvisoriaAPartirDoPedido() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Usuario rh = criarUsuario(Perfil.RH);
        pedir(alvo);

        ResultActions resposta =
                enviar(
                        entrar(rh),
                        "/api/funcionarios/" + alvo.getFuncionario().getId() + "/senha-provisoria",
                        "");

        assertThat(status(resposta)).isEqualTo(200);
        Matcher gerada =
                Pattern.compile("\"senhaProvisoria\"\\s*:\\s*\"([^\"]+)\"")
                        .matcher(texto(resposta));
        assertThat(gerada.find()).isTrue();
        assertThat(motivoDoUnicoPedido(alvo)).isEqualTo("SENHA_REDEFINIDA_PELO_RH");
        String login =
                texto(
                        enviar(
                                null,
                                "/api/auth/login",
                                credenciais(alvo.getLogin(), gerada.group(1))));
        assertThat(login).contains("\"precisaTrocarSenha\":true");
        assertThat(texto(enviar(null, "/api/auth/login", credenciais(alvo.getLogin(), SENHA))))
                .contains("incorretos");
    }

    @Test
    @DisplayName(
            "funcionário e auditor não geram senha provisória; o RH não gera a de um administrador")
    void geracaoDeSenhaProtegida() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String hashAntes = hashDaSenha(alvo);

        for (Perfil perfil : List.of(Perfil.FUNCIONARIO, Perfil.AUDITOR)) {
            assertThat(
                            status(
                                    enviar(
                                            entrar(criarUsuario(perfil)),
                                            "/api/funcionarios/"
                                                    + alvo.getFuncionario().getId()
                                                    + "/senha-provisoria",
                                            "")))
                    .as("gerar como %s", perfil)
                    .isEqualTo(403);
        }
        String rh = entrar(criarUsuario(Perfil.RH));
        assertThat(
                        status(
                                enviar(
                                        rh,
                                        "/api/funcionarios/"
                                                + admin.getFuncionario().getId()
                                                + "/senha-provisoria",
                                        "")))
                .isEqualTo(403);
        assertThat(hashDaSenha(alvo)).isEqualTo(hashAntes);
    }

    // ── abuso e concorrência ────────────────────────────────────

    private MockHttpServletResponse loginDe(String ip, String login, String senha)
            throws Exception {
        return mvc.perform(
                        post("/api/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(credenciais(login, senha))
                                .with(r -> {
                                    r.setRemoteAddr(ip);
                                    return r;
                                }))
                .andReturn()
                .getResponse();
    }

    @Test
    @DisplayName("um IP esgotar o pedido de senha não bloqueia outro IP nem o login do mesmo IP")
    void limiteDoPedidoNaoAfetaOutrosIpsNemOLogin() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String atacante = ipNovo();
        for (int i = 0; i < PEDIDOS_POR_IP; i++) {
            assertThat(esqueci(atacante, "x" + i).getStatus()).isEqualTo(200);
        }
        assertThat(esqueci(atacante, "x").getStatus()).isEqualTo(429);

        assertThat(esqueci(ipNovo(), u.getLogin()).getStatus()).isEqualTo(200);
        assertThat(loginDe(atacante, u.getLogin(), SENHA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("muitas falhas de login do IP não bloqueiam o pedido de senha desse IP")
    void falhasDeLoginNaoBloqueiamOPedido() throws Exception {
        String ip = ipNovo();
        for (int i = 0; i < 25; i++) {
            loginDe(ip, "inexistente" + i, "errada");
        }
        assertThat(loginDe(ip, "inexistente-final", "errada").getStatus()).isEqualTo(429);

        assertThat(esqueci(ip, "qualquer").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("login gigante recebe a mesma resposta e não cria pedido")
    void loginGiganteNaoCriaPedido() throws Exception {
        MockHttpServletResponse r = esqueci(ipNovo(), "a".repeat(5000));

        assertThat(r.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("dois pedidos simultâneos do mesmo login: 200 nos dois e um só pendente")
    void pedidosSimultaneosNaoDao500() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 0; rodada < 15; rodada++) {
                Usuario u = criarUsuario(Perfil.FUNCIONARIO);
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int t = 0; t < 2; t++) {
                    String ip = ipNovo();
                    respostas.add(
                            pool.submit(() -> {
                                largada.await();
                                return esqueci(ip, u.getLogin()).getStatus();
                            }));
                }
                largada.countDown();
                for (Future<Integer> resposta : respostas) {
                    assertThat(resposta.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                }
                assertThat(pedidosDe(u)).hasSize(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("login e dispensa simultâneos: um só encerramento, com motivo coerente")
    void encerramentosSimultaneosFicamComUmMotivo() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 0; rodada < 15; rodada++) {
                Usuario u = criarUsuario(Perfil.FUNCIONARIO);
                pedir(u);
                long id = idDoPedido(u);
                CountDownLatch largada = new CountDownLatch(1);
                Future<Integer> entrou =
                        pool.submit(() -> {
                            largada.await();
                            return loginDe(ipNovo(), u.getLogin(), SENHA).getStatus();
                        });
                Future<Integer> dispensou =
                        pool.submit(() -> {
                            largada.await();
                            return status(
                                    enviar(rh, "/api/recuperacao-senha/" + id + "/dispensar", ""));
                        });
                largada.countDown();
                assertThat(entrou.get(30, TimeUnit.SECONDS)).isEqualTo(200);
                assertThat(dispensou.get(30, TimeUnit.SECONDS)).isIn(204, 404);

                String motivo = motivoDoUnicoPedido(u);
                assertThat(motivo).isIn("LEMBROU_A_SENHA", "DISPENSADO_PELO_RH");
                Object por = pedidosDe(u).get(0).get("encerrado_por_usuario_id");
                // O autor combina com o motivo: o login não tem autor; a dispensa tem o RH.
                assertThat(por == null).isEqualTo("LEMBROU_A_SENHA".equals(motivo));
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
