package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** T4d: o que as telas de estabelecimento, pendências e vínculo em lote precisam da API. */
class TelasDeCadastroApiTest extends IntegracaoBase {

    private static final int LIMITE_DO_LOTE = 200;

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static String lote(Long estabelecimentoId, List<Long> ids) {
        String lista = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        return "{\"estabelecimentoId\":%s,\"funcionarioIds\":[%s]}"
                .formatted(estabelecimentoId, lista);
    }

    private static Long idDe(Usuario u) {
        return u.getFuncionario().getId();
    }

    // ── lista de opções ────────────────────────────────────────

    @Test
    @DisplayName("quem tem o CRUD de funcionários vê as opções de estabelecimento, só id e nome")
    void opcoesParaQuemCadastra() throws Exception {
        Estabelecimento ativo = criarEstabelecimento();
        Estabelecimento inativo = criarEstabelecimento();
        inativo.setAtivo(false);
        estabelecimentos.save(inativo);

        String corpo =
                texto(consultar(entrar(criarUsuario(Perfil.RH)), "/api/estabelecimentos/opcoes"));

        assertThat(corpo)
                .contains("\"id\":" + ativo.getId())
                .doesNotContain("\"id\":" + inativo.getId());
        assertThat(corpo).doesNotContain("documento").doesNotContain("nsrAtual");
    }

    @Test
    @DisplayName("funcionário comum e anônimo não veem as opções")
    void opcoesNegadas() throws Exception {
        assertThat(
                        status(
                                consultar(
                                        entrar(criarUsuario(Perfil.FUNCIONARIO)),
                                        "/api/estabelecimentos/opcoes")))
                .isEqualTo(403);
        exigirNegado(consultar(null, "/api/estabelecimentos/opcoes"));
    }

    // ── documento do estabelecimento ───────────────────────────

    @Test
    @DisplayName("o documento não muda depois da primeira marcação, mas o nome continua editável")
    void documentoTravadoComMarcacoes() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario funcionario = criarUsuario(Perfil.FUNCIONARIO, est);
        assertThat(status(baterPonto(entrar(funcionario), "ENTRADA"))).isEqualTo(200);
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String caminho = "/api/estabelecimentos/" + est.getId();

        ResultActions trocaDocumento =
                substituir(
                        admin, caminho, "{\"documento\":\"%s\"}".formatted(CnpjsDeTeste.proximo()));
        ResultActions mesmoDocumento =
                substituir(
                        admin,
                        caminho,
                        "{\"documento\":\"%s\",\"nome\":\"Novo nome\"}"
                                .formatted(est.getDocumento()));

        assertThat(status(trocaDocumento)).isEqualTo(400);
        assertThat(texto(trocaDocumento)).contains("já tem marcações");
        assertThat(status(mesmoDocumento)).isEqualTo(200);
        assertThat(texto(mesmoDocumento)).contains("Novo nome");
    }

    @Test
    @DisplayName("sem marcações o documento ainda pode ser corrigido")
    void documentoLivreSemMarcacoes() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        ResultActions resposta =
                substituir(
                        admin,
                        "/api/estabelecimentos/" + est.getId(),
                        "{\"documento\":\"%s\"}".formatted(CnpjsDeTeste.proximo()));

        assertThat(status(resposta)).isEqualTo(200);
    }

    // ── aviso antes de marcar ──────────────────────────────────

    @Test
    @DisplayName("tipos disponíveis avisa que o cadastro está incompleto, e diz o motivo")
    void avisoDeCadastroIncompleto() throws Exception {
        String semEstabelecimento =
                texto(
                        consultar(
                                entrar(criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO)),
                                "/api/ponto/tipos-disponiveis"));
        String semCpf =
                texto(
                        consultar(
                                entrar(criarUsuarioSemCpf(Perfil.FUNCIONARIO)),
                                "/api/ponto/tipos-disponiveis"));

        assertThat(semEstabelecimento)
                .contains("\"cadastroCompleto\":false")
                .contains("não está vinculado a um estabelecimento ativo");
        assertThat(semCpf).contains("\"cadastroCompleto\":false").contains("não tem CPF");
    }

    @Test
    @DisplayName("cadastro completo não traz aviso")
    void semAvisoQuandoCompleto() throws Exception {
        String corpo =
                texto(
                        consultar(
                                entrar(criarUsuario(Perfil.FUNCIONARIO)),
                                "/api/ponto/tipos-disponiveis"));

        assertThat(corpo)
                .contains("\"cadastroCompleto\":true")
                .contains("\"pendenciaDoCadastro\":null");
    }

    // ── vínculo em lote ────────────────────────────────────────

    @Test
    @DisplayName("RH vincula vários funcionários de uma vez e eles passam a poder marcar")
    void vinculaEmLote() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario a = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        Usuario b = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));

        ResultActions resposta =
                alterar(
                        rh,
                        "/api/funcionarios/estabelecimento",
                        lote(est.getId(), List.of(idDe(a), idDe(b))));

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(texto(resposta)).contains("\"estabelecimentoId\":" + est.getId());
        assertThat(status(baterPonto(entrar(a), "ENTRADA"))).isEqualTo(200);
        assertThat(status(baterPonto(entrar(b), "ENTRADA"))).isEqualTo(200);
    }

    @Test
    @DisplayName("tudo ou nada: um id que não existe na lista impede o vínculo de todos")
    void tudoOuNada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario a = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));

        ResultActions resposta =
                alterar(
                        rh,
                        "/api/funcionarios/estabelecimento",
                        lote(est.getId(), List.of(idDe(a), 999_999_999L)));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(funcionarios.findById(idDe(a)).orElseThrow().getEstabelecimento()).isNull();
    }

    @Test
    @DisplayName("estabelecimento inativo ou inexistente é recusado")
    void estabelecimentoInvalido() throws Exception {
        Estabelecimento inativo = criarEstabelecimento();
        inativo.setAtivo(false);
        estabelecimentos.save(inativo);
        Usuario a = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));

        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(inativo.getId(), List.of(idDe(a))))))
                .isEqualTo(400);
        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(999_999_999L, List.of(idDe(a))))))
                .isEqualTo(400);
        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(null, List.of(idDe(a))))))
                .isEqualTo(400);
        assertThat(funcionarios.findById(idDe(a)).orElseThrow().getEstabelecimento()).isNull();
    }

    @Test
    @DisplayName("lista vazia, repetida ou acima do limite é recusada")
    void listaInvalida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario a = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));
        List<Long> grande = LongStream.rangeClosed(1, LIMITE_DO_LOTE + 1).boxed().toList();

        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(est.getId(), List.of()))))
                .isEqualTo(400);
        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(est.getId(), List.of(idDe(a), idDe(a))))))
                .isEqualTo(400);
        assertThat(
                        status(
                                alterar(
                                        rh,
                                        "/api/funcionarios/estabelecimento",
                                        lote(est.getId(), grande))))
                .isEqualTo(400);
    }

    @Test
    @DisplayName("funcionário comum não vincula em lote")
    void loteNegadoAoFuncionario() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario a = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);

        assertThat(
                        status(
                                alterar(
                                        entrar(a),
                                        "/api/funcionarios/estabelecimento",
                                        lote(est.getId(), List.of(idDe(a))))))
                .isEqualTo(403);
        exigirNegado(
                alterar(
                        null,
                        "/api/funcionarios/estabelecimento",
                        lote(est.getId(), List.of(idDe(a)))));
    }

    @Test
    @DisplayName("RH não move um administrador de estabelecimento, e ninguém da lista é alterado")
    void rhNaoAlteraAdministrador() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario comum = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);
        Usuario admin = criarUsuarioSemEstabelecimento(Perfil.ADMIN);
        String rh = entrar(criarUsuario(Perfil.RH));

        ResultActions resposta =
                alterar(
                        rh,
                        "/api/funcionarios/estabelecimento",
                        lote(est.getId(), List.of(idDe(comum), idDe(admin))));

        assertThat(status(resposta)).isEqualTo(403);
        assertThat(funcionarios.findById(idDe(comum)).orElseThrow().getEstabelecimento()).isNull();
        assertThat(funcionarios.findById(idDe(admin)).orElseThrow().getEstabelecimento()).isNull();
    }
}
