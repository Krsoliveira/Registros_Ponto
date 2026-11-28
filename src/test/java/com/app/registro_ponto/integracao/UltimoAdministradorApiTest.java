package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * #107: o último administrador ativo não pode ser desativado nem rebaixado, nem por ele mesmo, nem
 * por dois administradores ao mesmo tempo. O banco de teste é compartilhado e tem outros
 * administradores; cada teste desliga os demais pelo dono do banco e religa no fim.
 */
class UltimoAdministradorApiTest extends IntegracaoBase {

    private static final String MENSAGEM = "último administrador ativo";

    @Autowired private ConexaoDoDono dono;

    private final List<Long> desligadosPeloTeste = new ArrayList<>();

    /** Deixa ativos só os administradores informados; os outros voltam ao normal no fim. */
    private void soEstesAdministradores(Usuario... manter) {
        List<Long> manterIds = java.util.Arrays.stream(manter).map(Usuario::getId).toList();
        List<Long> outros =
                dono
                        .jdbc()
                        .queryForList(
                                "SELECT id FROM usuarios WHERE perfil = 'ADMIN' AND ativo = true",
                                Long.class)
                        .stream()
                        .filter(id -> !manterIds.contains(id))
                        .toList();
        for (Long id : outros) {
            dono.jdbc().update("UPDATE usuarios SET ativo = false WHERE id = ?", id);
        }
        desligadosPeloTeste.addAll(outros);
    }

    @AfterEach
    void religar() {
        for (Long id : desligadosPeloTeste) {
            dono.jdbc().update("UPDATE usuarios SET ativo = true WHERE id = ?", id);
        }
        desligadosPeloTeste.clear();
    }

    private int status(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private String corpo(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private boolean ativo(Usuario u) {
        return dono.jdbc()
                .queryForObject(
                        "SELECT ativo FROM usuarios WHERE id = ?", Boolean.class, u.getId());
    }

    private String perfil(Usuario u) {
        return dono.jdbc()
                .queryForObject(
                        "SELECT perfil FROM usuarios WHERE id = ?", String.class, u.getId());
    }

    private static String caminho(Usuario u, String sufixo) {
        return "/api/funcionarios/" + u.getFuncionario().getId() + sufixo;
    }

    @Test
    @DisplayName("o único administrador não se desativa nem se rebaixa: 409 com a explicação")
    void unicoAdministrador() throws Exception {
        Usuario unico = criarUsuario(Perfil.ADMIN);
        soEstesAdministradores(unico);
        String token = entrar(unico);

        var porPatch = alterar(token, caminho(unico, "/desativar"));
        var porPutAtivo = substituir(token, caminho(unico, ""), "{\"ativo\":false}");
        var porPutPerfil = substituir(token, caminho(unico, ""), "{\"perfil\":\"RH\"}");

        assertThat(status(porPatch)).isEqualTo(409);
        assertThat(corpo(porPatch)).contains(MENSAGEM);
        assertThat(status(porPutAtivo)).isEqualTo(409);
        assertThat(status(porPutPerfil)).isEqualTo(409);
        assertThat(ativo(unico)).isTrue();
        assertThat(perfil(unico)).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("com dois administradores um pode desativar o outro, e o que sobra fica protegido")
    void doisAdministradores() throws Exception {
        Usuario a = criarUsuario(Perfil.ADMIN);
        Usuario b = criarUsuario(Perfil.ADMIN);
        soEstesAdministradores(a, b);
        String token = entrar(a);

        assertThat(status(alterar(token, caminho(b, "/desativar")))).isEqualTo(200);
        assertThat(ativo(b)).isFalse();

        assertThat(status(alterar(token, caminho(a, "/desativar")))).isEqualTo(409);
        assertThat(ativo(a)).isTrue();
    }

    @Test
    @DisplayName("rebaixar um administrador quando há outro funciona e vale na hora")
    void rebaixarComOutroAdministrador() throws Exception {
        Usuario a = criarUsuario(Perfil.ADMIN);
        Usuario b = criarUsuario(Perfil.ADMIN);
        soEstesAdministradores(a, b);
        String tokenA = entrar(a);
        String tokenB = entrar(b);
        String corpoPermissao = "{\"perfis\":[\"ADMIN\",\"RH\"]}";
        String rotaAdmin = "/api/permissoes/recursos/FUNCIONARIO_CRUD";
        assertThat(status(substituir(tokenB, rotaAdmin, corpoPermissao))).isEqualTo(200);

        assertThat(status(substituir(tokenA, caminho(b, ""), "{\"perfil\":\"RH\"}")))
                .isEqualTo(200);

        assertThat(perfil(b)).isEqualTo("RH");
        assertThat(status(substituir(tokenB, rotaAdmin, corpoPermissao))).isEqualTo(403);
    }

    @Test
    @DisplayName("dois administradores se desativando ao mesmo tempo: nunca zera os ativos")
    void concorrencia() throws Exception {
        Usuario a = criarUsuario(Perfil.ADMIN);
        Usuario b = criarUsuario(Perfil.ADMIN);
        soEstesAdministradores(a, b);
        String tokenA = entrar(a);
        String tokenB = entrar(b);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 0; rodada < 5; rodada++) {
                dono.jdbc()
                        .update(
                                "UPDATE usuarios SET ativo = true WHERE id IN (?, ?)",
                                a.getId(),
                                b.getId());
                java.util.concurrent.CountDownLatch largada =
                        new java.util.concurrent.CountDownLatch(1);
                Callable<Integer> aDesativaB =
                        () -> {
                            largada.await();
                            return status(alterar(tokenA, caminho(b, "/desativar")));
                        };
                Callable<Integer> bDesativaA =
                        () -> {
                            largada.await();
                            return status(alterar(tokenB, caminho(a, "/desativar")));
                        };
                Future<Integer> fa = pool.submit(aDesativaB);
                Future<Integer> fb = pool.submit(bDesativaA);
                largada.countDown();

                List<Integer> respostas = List.of(fa.get(), fb.get());

                // Uma desativação passa e a outra não. A que não passa é 409 (o bloqueio a fez
                // esperar e ela viu só um administrador) ou 401 (o outro já desativou quem pediu, e
                // a
                // conta deixou de valer antes de a requisição chegar à regra: sem autenticação
                // válida
                // a resposta é 401). Nunca 200 e 200.
                assertThat(respostas).as("rodada %d", rodada).containsOnlyOnce(200);
                assertThat(respostas)
                        .as("rodada %d", rodada)
                        .filteredOn(status -> status != 200)
                        .singleElement()
                        .isIn(409, 401);
                long ativos =
                        dono.jdbc()
                                .queryForObject(
                                        "SELECT count(*) FROM usuarios WHERE id IN (?, ?) AND ativo = true",
                                        Long.class,
                                        a.getId(),
                                        b.getId());
                assertThat(ativos).as("rodada %d", rodada).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("quem não é administrador continua podendo ser desativado e rebaixado")
    void naoAdministradorNaoEAfetado() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        soEstesAdministradores(admin);
        Usuario rh = criarUsuario(Perfil.RH);
        String token = entrar(admin);

        assertThat(status(substituir(token, caminho(rh, ""), "{\"perfil\":\"FUNCIONARIO\"}")))
                .isEqualTo(200);
        assertThat(status(alterar(token, caminho(rh, "/desativar")))).isEqualTo(200);
        assertThat(ativo(rh)).isFalse();
    }
}
