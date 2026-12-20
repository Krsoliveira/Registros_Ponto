package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

/** #230: a gestão das contas de acesso sem funcionário vinculado, só pelo administrador. */
class ContaDeAcessoApiTest extends IntegracaoBase {

    @Autowired private ConexaoDoDono dono;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ObjectMapper json = new ObjectMapper();
    private final List<Long> criadas = new ArrayList<>();

    /** As contas criadas aqui não podem sobrar como administradores de outros testes. */
    @AfterEach
    void desligarCriadas() {
        criadas.forEach(
                id -> dono.jdbc().update("UPDATE usuarios SET ativo = false WHERE id = ?", id));
        criadas.clear();
    }

    private Usuario conta(Perfil perfil) {
        Usuario u = new Usuario();
        u.setLogin("conta-" + UUID.randomUUID().toString().substring(0, 8));
        u.setSenha(passwordEncoder.encode(SENHA));
        u.setPerfil(perfil);
        u.setAtivo(true);
        u.setSenhaProvisoria(false);
        u = usuarios.save(u);
        criadas.add(u.getId());
        return u;
    }

    private static String rota(Usuario u, String acao) {
        return "/api/contas/" + u.getId() + acao;
    }

    private static int status(ResultActions r) {
        return r.andReturn().getResponse().getStatus();
    }

    private static String corpo(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private boolean ativa(Usuario u) {
        return usuarios.findById(u.getId()).orElseThrow().isAtivo();
    }

    @Test
    @DisplayName("lista só as contas sem funcionário, sem hash de senha, marcando a própria")
    void lista() throws Exception {
        Usuario admin = conta(Perfil.ADMIN);
        Usuario comFuncionario = criarUsuario(Perfil.ADMIN);
        criadas.add(comFuncionario.getId());

        String resposta = corpo(consultar(entrar(admin), "/api/contas?tamanho=200"));

        assertThat(resposta)
                .contains(admin.getLogin())
                .doesNotContain(comFuncionario.getLogin(), "senha");
        JsonNode minha = null;
        for (JsonNode item : json.readTree(resposta)) {
            if (item.get("id").asLong() == admin.getId()) {
                minha = item;
            }
        }
        assertThat(minha).isNotNull();
        assertThat(minha.get("propria").asBoolean()).isTrue();
        assertThat(minha.get("ativo").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("RH, funcionário e auditor recebem 403 em tudo; sem login, 401")
    void soAdministrador() throws Exception {
        Usuario alvo = conta(Perfil.ADMIN);
        for (Perfil perfil : List.of(Perfil.RH, Perfil.FUNCIONARIO, Perfil.AUDITOR)) {
            String token = entrar(criarUsuario(perfil));
            assertThat(status(consultar(token, "/api/contas"))).as("%s", perfil).isEqualTo(403);
            assertThat(status(alterar(token, rota(alvo, "/desativar")))).isEqualTo(403);
            assertThat(status(alterar(token, rota(alvo, "/ativar")))).isEqualTo(403);
            assertThat(status(enviar(token, rota(alvo, "/senha-provisoria"), "{}"))).isEqualTo(403);
        }
        assertThat(status(consultar(null, "/api/contas"))).isEqualTo(401);
        assertThat(ativa(alvo)).isTrue();
    }

    @Test
    @DisplayName("desativar derruba a sessão, e reativar não traz o token antigo de volta")
    void desativarEReativar() throws Exception {
        Usuario admin = conta(Perfil.ADMIN);
        Usuario alvo = conta(Perfil.ADMIN);
        String token = entrar(admin);
        String tokenDoAlvo = entrar(alvo);

        assertThat(status(alterar(token, rota(alvo, "/desativar")))).isEqualTo(200);
        assertThat(ativa(alvo)).isFalse();
        assertThat(status(consultar(tokenDoAlvo, "/api/contas"))).isEqualTo(401);

        assertThat(status(alterar(token, rota(alvo, "/ativar")))).isEqualTo(200);
        assertThat(ativa(alvo)).isTrue();
        assertThat(status(consultar(tokenDoAlvo, "/api/contas"))).isEqualTo(401);
        assertThat(entrar(alvo)).isNotBlank();
    }

    @Test
    @DisplayName("ninguém desativa a própria conta nem gera senha para si por aqui")
    void propriaConta() throws Exception {
        Usuario admin = conta(Perfil.ADMIN);
        String token = entrar(admin);

        var desativar = alterar(token, rota(admin, "/desativar"));
        var senha = enviar(token, rota(admin, "/senha-provisoria"), "{}");

        assertThat(status(desativar)).isEqualTo(400);
        assertThat(corpo(desativar)).contains("própria conta");
        assertThat(status(senha)).isEqualTo(400);
        assertThat(ativa(admin)).isTrue();
    }

    @Test
    @DisplayName("conta de funcionário ou inexistente não é alterada por esta rota")
    void soContaSemFuncionario() throws Exception {
        String token = entrar(conta(Perfil.ADMIN));
        Usuario pessoa = criarUsuario(Perfil.FUNCIONARIO);

        assertThat(status(alterar(token, rota(pessoa, "/desativar")))).isEqualTo(400);
        assertThat(status(alterar(token, "/api/contas/999999999/desativar"))).isEqualTo(400);
        assertThat(ativa(pessoa)).isTrue();
    }

    @Test
    @DisplayName("senha provisória: vale uma vez mostrada, derruba a sessão e exige troca")
    void senhaProvisoria() throws Exception {
        String token = entrar(conta(Perfil.ADMIN));
        Usuario alvo = conta(Perfil.ADMIN);
        String tokenDoAlvo = entrar(alvo);

        var resposta = enviar(token, rota(alvo, "/senha-provisoria"), "{}");

        assertThat(status(resposta)).isEqualTo(200);
        String senha = json.readTree(corpo(resposta)).get("senhaProvisoria").asText();
        assertThat(status(consultar(tokenDoAlvo, "/api/contas"))).isEqualTo(401);
        String login = corpo(enviar(null, "/api/auth/login", credenciais(alvo.getLogin(), senha)));
        assertThat(json.readTree(login).get("precisaTrocarSenha").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("dois administradores se desativando ao mesmo tempo: nunca zera os dois")
    void concorrencia() throws Exception {
        Usuario a = conta(Perfil.ADMIN);
        Usuario b = conta(Perfil.ADMIN);
        List<Long> outros =
                dono.jdbc()
                        .queryForList(
                                "SELECT id FROM usuarios WHERE perfil = 'ADMIN' AND ativo = true"
                                        + " AND id NOT IN (?, ?)",
                                Long.class,
                                a.getId(),
                                b.getId());
        outros.forEach(
                id -> dono.jdbc().update("UPDATE usuarios SET ativo = false WHERE id = ?", id));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            String tokenA = entrar(a);
            String tokenB = entrar(b);
            CountDownLatch largada = new CountDownLatch(1);
            Future<Integer> fa =
                    pool.submit(() -> {
                        largada.await();
                        return status(alterar(tokenA, rota(b, "/desativar")));
                    });
            Future<Integer> fb =
                    pool.submit(() -> {
                        largada.await();
                        return status(alterar(tokenB, rota(a, "/desativar")));
                    });
            largada.countDown();

            // 409 pela regra, ou 401 se quem pediu já tinha sido desativado antes de chegar a ela.
            List<Integer> respostas = List.of(fa.get(), fb.get());
            assertThat(respostas).containsOnlyOnce(200);
            assertThat(respostas).filteredOn(s -> s != 200).singleElement().isIn(409, 401);
            assertThat(List.of(ativa(a), ativa(b))).containsOnlyOnce(true);
        } finally {
            pool.shutdownNow();
            outros.forEach(
                    id -> dono.jdbc().update("UPDATE usuarios SET ativo = true WHERE id = ?", id));
        }
    }
}
