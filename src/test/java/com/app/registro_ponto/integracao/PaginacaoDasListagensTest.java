package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** #18: toda listagem tem teto de tamanho, o corpo continua um array e o total vai no cabeçalho. */
class PaginacaoDasListagensTest extends IntegracaoBase {

    private static final String TOTAL = "X-Total-Count";
    private static final Pattern ID = Pattern.compile("\"id\":(\\d+)");
    private static final JsonMapper JSON = new JsonMapper();

    private MockHttpServletResponse get(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private static long total(MockHttpServletResponse r) {
        return Long.parseLong(r.getHeader(TOTAL));
    }

    /** Quantos elementos a lista tem: contar os "id" somaria também os de objetos aninhados. */
    private static int itens(String json) {
        return JSON.readTree(json).size();
    }

    @Test
    @DisplayName("#189: a contagem de itens ignora os ids de objetos aninhados")
    void contaItensENaoIds() {
        assertThat(itens("[{\"id\":1,\"cargo\":{\"id\":2}},{\"id\":3,\"cargo\":null}]"))
                .isEqualTo(2);
    }

    // ── funcionários ────────────────────────────────────────────

    @Test
    @DisplayName("sem parâmetros a lista é o array de sempre, com o total no cabeçalho")
    void contratoCompativel() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse r = get(rh, "/api/funcionarios");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString()).startsWith("[{");
        assertThat(total(r)).isGreaterThanOrEqualTo(2);
        assertThat(itens(r.getContentAsString())).isLessThanOrEqualTo(200);
    }

    @Test
    @DisplayName("tamanho e página recortam a lista; o total não muda")
    void recorta() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        for (int i = 0; i < 4; i++) {
            criarUsuario(Perfil.FUNCIONARIO);
        }

        MockHttpServletResponse p0 = get(rh, "/api/funcionarios?pagina=0&tamanho=2");
        MockHttpServletResponse p1 = get(rh, "/api/funcionarios?pagina=1&tamanho=2");

        assertThat(itens(p0.getContentAsString())).isEqualTo(2);
        assertThat(itens(p1.getContentAsString())).isEqualTo(2);
        assertThat(p0.getContentAsString()).isNotEqualTo(p1.getContentAsString());
        assertThat(total(p0)).isGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName(
            "tamanho absurdo vai ao teto, zero ou negativo vira 1, página negativa vira a primeira")
    void limitesDoTamanho() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        criarUsuario(Perfil.FUNCIONARIO);

        assertThat(itens(get(rh, "/api/funcionarios?tamanho=999999").getContentAsString()))
                .isLessThanOrEqualTo(200);
        assertThat(itens(get(rh, "/api/funcionarios?tamanho=0").getContentAsString())).isEqualTo(1);
        assertThat(itens(get(rh, "/api/funcionarios?tamanho=-7").getContentAsString()))
                .isEqualTo(1);
        assertThat(get(rh, "/api/funcionarios?pagina=-1&tamanho=1").getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("página além do fim vem vazia, com o total certo")
    void paginaAlemDoFim() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));

        MockHttpServletResponse r = get(rh, "/api/funcionarios?pagina=100000&tamanho=10");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString()).isEqualTo("[]");
        assertThat(total(r)).isPositive();
    }

    @Test
    @DisplayName("nomes ignoram caixa e empatam pelo id, inclusive entre páginas")
    void ordemPorNome() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String prefixo = "Ordenacao244-" + UUID.randomUUID() + " ";
        List<Long> ids = new ArrayList<>();
        for (String nome : List.of("zebra", "Alfa", "alfa", "Beta")) {
            var funcionario = criarUsuario(Perfil.FUNCIONARIO).getFuncionario();
            funcionario.setNome(prefixo + nome);
            funcionarios.save(funcionario);
            ids.add(funcionario.getId());
        }
        List<Long> todos = new ArrayList<>();
        for (int pagina = 0; ; pagina++) {
            var resposta = get(rh, "/api/funcionarios?ativo=true&tamanho=100&pagina=" + pagina);
            assertThat(resposta.getStatus()).isEqualTo(200);
            var itens = JSON.readTree(resposta.getContentAsString());
            itens.forEach(item -> todos.add(item.get("id").asLong()));
            if (itens.size() < 100) break;
        }
        List<Long> esperados = List.of(ids.get(1), ids.get(2), ids.get(3), ids.get(0));
        assertThat(todos.stream().filter(ids::contains).toList())
                .containsExactlyElementsOf(esperados);
        for (Long id : esperados) {
            int posicao = todos.indexOf(id);
            var pagina = get(rh, "/api/funcionarios?ativo=true&tamanho=1&pagina=" + posicao);
            assertThat(JSON.readTree(pagina.getContentAsString()).get(0).get("id").asLong())
                    .isEqualTo(id);
        }
    }

    // ── cargos ──────────────────────────────────────────────────

    @Test
    @DisplayName("cargos também são paginados, com o total no cabeçalho")
    void cargos() throws Exception {
        // Os quatro tipos existem desde a V12; o RH lê a lista (criar é só do administrador).
        String rh = entrar(criarUsuario(Perfil.RH));

        MockHttpServletResponse r = get(rh, "/api/cargos?tamanho=2");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(itens(r.getContentAsString())).isEqualTo(2);
        assertThat(total(r)).isGreaterThanOrEqualTo(4);
        assertThat(get(rh, "/api/cargos?grupo=OPERACIONAL&tamanho=1").getHeader(TOTAL)).isNotNull();
    }

    // ── histórico do funcionário ────────────────────────────────

    @Test
    @DisplayName("o histórico do funcionário é paginado, da mais recente para a mais antiga")
    void historico() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        for (int i = 0; i < 5; i++) {
            semearMarcacao(u.getFuncionario(), est, "ENTRADA");
        }
        String token = entrar(u);

        MockHttpServletResponse p0 = get(token, "/api/ponto/registros?pagina=0&tamanho=2");
        MockHttpServletResponse p2 = get(token, "/api/ponto/registros?pagina=2&tamanho=2");
        MockHttpServletResponse p3 = get(token, "/api/ponto/registros?pagina=3&tamanho=2");

        assertThat(total(p0)).isEqualTo(5);
        assertThat(itens(p0.getContentAsString())).isEqualTo(2);
        assertThat(itens(p2.getContentAsString())).isEqualTo(1);
        assertThat(p3.getContentAsString()).isEqualTo("[]");
        Matcher ids = ID.matcher(p0.getContentAsString());
        ids.find();
        long primeiro = Long.parseLong(ids.group(1));
        ids.find();
        assertThat(Long.parseLong(ids.group(1))).isLessThan(primeiro);
    }

    // ── período do resumo ───────────────────────────────────────

    @Test
    @DisplayName("o resumo recusa período personalizado maior que 366 dias")
    void periodoDoResumo() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));
        String base = "/api/ponto/resumo?filtro=custom&";

        assertThat(get(token, base + "dataInicio=2020-01-01&dataFim=2026-01-01").getStatus())
                .isEqualTo(400);
        assertThat(get(token, base + "dataInicio=2025-01-01&dataFim=2026-01-03").getStatus())
                .isEqualTo(400);
        assertThat(get(token, base + "dataInicio=2025-01-01&dataFim=2026-01-02").getStatus())
                .as("366 dias é o limite e ainda vale")
                .isEqualTo(200);
        assertThat(get(token, base + "dataInicio=2025-01-01&dataFim=2026-01-01").getStatus())
                .isEqualTo(200);
    }
}
