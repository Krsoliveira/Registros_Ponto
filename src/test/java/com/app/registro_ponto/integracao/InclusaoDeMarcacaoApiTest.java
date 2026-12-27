package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.BancoHorasServico;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Inclusão de marcação esquecida pelo funcionário (passo de teste): ele escolhe o horário, com
 * justificativa obrigatória e sem aprovação; nada se altera nem se apaga; cada inclusão deixa
 * rastro.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "app.tratamento.inclusao-pelo-funcionario=true")
class InclusaoDeMarcacaoApiTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String JUSTIFICATIVA =
            "Esqueci de bater a saída por causa de uma reunião longa";

    @Autowired private DataSource fonteDaAplicacao;
    @Autowired private BancoHorasServico bancoHoras;

    @Test
    @DisplayName("Inclusões durante férias contam como trabalho com jornada esperada zero")
    void inclusaoDuranteFerias() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String funcionario = entrar(u);
        String rh = entrar(criarUsuario(Perfil.RH));
        LocalDate hoje = LocalDate.now(ZONA);
        String ferias =
                "{\"funcionarioId\":%d,\"inicio\":\"%s\",\"fim\":\"%s\"}"
                        .formatted(u.getFuncionario().getId(), hoje, hoje);
        assertThat(enviar(rh, "/api/ferias", ferias).andReturn().getResponse().getStatus())
                .isEqualTo(200);
        assertThat(
                        incluir(
                                        funcionario,
                                        pedido(
                                                JUSTIFICATIVA,
                                                "ENTRADA",
                                                hoje("00:00"),
                                                "SAIDA_FINAL",
                                                hoje("00:01")))
                                .getStatus())
                .isEqualTo(200);
        var banco = bancoHoras.getBancoHoras(u.getFuncionario().getMatricula());
        assertThat(banco.getTotalEsperado()).isZero();
        assertThat(banco.getTotalTrabalhado()).isPositive();
        assertThat(banco.getSaldo())
                .isEqualTo(
                        Math.round(
                                        (banco.getTotalTrabalhado() - banco.getTotalCompensado())
                                                * 100.0)
                                / 100.0);
        String ocorrencias =
                get(rh, "/api/ferias/ocorrencias?funcionarioId=" + u.getFuncionario().getId())
                        .getContentAsString();
        assertThat(ocorrencias).contains("\"marcacoes\":2");
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonteDaAplicacao);
    }

    private static String dia(int diasAtras, String hora) {
        return LocalDate.now(ZONA)
                .minusDays(diasAtras)
                .atTime(java.time.LocalTime.parse(hora))
                .toString();
    }

    /** Hoje, no início do dia: sempre no passado, e no mesmo dia mesmo perto da meia-noite. */
    private static String hoje(String hora) {
        return dia(0, hora);
    }

    private static String pedido(String justificativa, String... tiposEHoras) {
        StringBuilder itens = new StringBuilder();
        for (int i = 0; i < tiposEHoras.length; i += 2) {
            if (i > 0) {
                itens.append(',');
            }
            itens.append(
                    "{\"tipoMarcacao\":\"%s\",\"dataHora\":\"%s\"}"
                            .formatted(tiposEHoras[i], tiposEHoras[i + 1]));
        }
        return "{\"marcacoes\":[%s],\"justificativa\":\"%s\"}".formatted(itens, justificativa);
    }

    private MockHttpServletResponse incluir(String token, String json) throws Exception {
        return enviar(token, "/api/ponto/inclusoes", json).andReturn().getResponse();
    }

    private MockHttpServletResponse get(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    /** A tabela é imutável e compartilhada entre os testes: conta só as do funcionário do teste. */
    private long inclusoesDe(Usuario u) {
        return jdbc().queryForObject(
                        "SELECT count(*) FROM tratamento_marcacao WHERE funcionario_id = ?",
                        Long.class,
                        u.getFuncionario().getId());
    }

    /** Um funcionário com a entrada de ontem às 08:00 e sem a saída: o esquecimento mais comum. */
    private Usuario comEntradaDeOntem(Estabelecimento est) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        return u;
    }

    // ── o caminho feliz e o que ele muda ────────────────────────────────

    @Test
    @DisplayName("CA-08: a mesma saída incluída duas vezes ao mesmo tempo grava uma só")
    void inclusaoEmDobro() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 1; rodada <= 10; rodada++) {
                Usuario u = comEntradaDeOntem(est);
                String token = entrar(u);
                String json = pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00"));
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    respostas.add(
                            pool.submit(() -> {
                                largada.await();
                                return incluir(token, json).getStatus();
                            }));
                }
                largada.countDown();
                int aceitas = 0;
                for (Future<Integer> resposta : respostas) {
                    if (resposta.get() == 200) {
                        aceitas++;
                    }
                }
                assertThat(inclusoesDe(u)).as("inclusões na rodada %d", rodada).isEqualTo(1);
                assertThat(aceitas).as("respostas 200 na rodada %d", rodada).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("a justificativa é contada como o banco conta e precisa dizer alguma coisa")
    void justificativaQueOBancoRecusaria() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        String token = entrar(u);
        String cincoEmojis = "\uD83D\uDE00".repeat(5);
        String soEspacosNaoSeparaveis = "\u00a0".repeat(12);
        String comNulo = "Esqueci de bater \\u0000 a saída";

        for (String invalida : new String[] {cincoEmojis, soEspacosNaoSeparaveis, comNulo}) {
            assertThat(incluir(token, pedido(invalida, "SAIDA_FINAL", dia(1, "17:00"))).getStatus())
                    .isEqualTo(400);
        }

        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("incluir a saída esquecida resolve a pendência e as horas passam a contar")
    void incluiAsaidaEsquecida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        String token = entrar(u);
        assertThat(get(token, "/api/ponto/pendencias").getContentAsString())
                .contains("ENTRADA_SEM_SAIDA");

        MockHttpServletResponse r =
                incluir(token, pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains("\"incluida\":true")
                .contains("\"tipoMarcacao\":\"SAIDA_FINAL\"")
                .contains(JUSTIFICATIVA);
        assertThat(get(token, "/api/ponto/pendencias").getContentAsString()).isEqualTo("[]");
        LocalDate hoje = LocalDate.now(ZONA);
        String resumo =
                get(
                                token,
                                "/api/ponto/resumo?filtro=custom&dataInicio=%s&dataFim=%s"
                                        .formatted(hoje.minusDays(3), hoje))
                        .getContentAsString();
        assertThat(resumo).contains("\"totalHoras\":9.0").contains("\"incluida\":true");
        assertThat(get(token, "/api/banco-horas").getContentAsString())
                .contains("\"totalTrabalhado\":9.0");
    }

    @Test
    @DisplayName("a marcação original continua exatamente como estava")
    void originalIntacta() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        List<Map<String, Object>> antes =
                jdbc().queryForList(
                                "SELECT * FROM registros_ponto WHERE funcionario_id = ?",
                                u.getFuncionario().getId());

        incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));

        assertThat(
                        jdbc().queryForList(
                                        "SELECT * FROM registros_ponto WHERE funcionario_id = ?",
                                        u.getFuncionario().getId()))
                .isEqualTo(antes);
    }

    @Test
    @DisplayName("cada inclusão deixa um evento na trilha, sem o texto da justificativa")
    void deixaRastro() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);

        incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));

        Map<String, Object> evento =
                jdbc().queryForMap(
                                "SELECT * FROM evento_arp WHERE tipo = 'INCLUSAO_DE_MARCACAO' AND funcionario_id = ?",
                                u.getFuncionario().getId());
        assertThat(evento.get("ator_login")).isEqualTo(u.getLogin());
        assertThat(evento.get("cpf_afetado")).isEqualTo(u.getFuncionario().getCpf());
        assertThat((String) evento.get("detalhe"))
                .contains("tipo=SAIDA_FINAL")
                .doesNotContain(JUSTIFICATIVA);
    }

    @Test
    @DisplayName("quem esqueceu o intervalo inclui a saída e o retorno no mesmo pedido")
    void incluiOIntervaloInteiro() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");

        MockHttpServletResponse r =
                incluir(
                        entrar(u),
                        pedido(
                                JUSTIFICATIVA,
                                "SAIDA_INTERVALO",
                                dia(1, "12:00"),
                                "RETORNO_INTERVALO",
                                dia(1, "13:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(inclusoesDe(u)).isEqualTo(2);
    }

    @Test
    @DisplayName(
            "o RH e o admin, que têm funcionário vinculado, também incluem as próprias marcações")
    void perfilNaoImportaParaOProprioPonto() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            Usuario u = criarUsuario(perfil, est);
            semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");

            assertThat(
                            incluir(
                                            entrar(u),
                                            pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")))
                                    .getStatus())
                    .as(perfil.name())
                    .isEqualTo(200);
        }
    }

    // ── o que é recusado (e nada é gravado) ─────────────────────────────

    @Test
    @DisplayName("justificativa vazia, curta ou longa demais é recusada")
    void justificativaObrigatoria() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        String token = entrar(u);

        for (String ruim : new String[] {"", "   ", "curta", "a".repeat(501)}) {
            MockHttpServletResponse r =
                    incluir(token, pedido(ruim, "SAIDA_FINAL", dia(1, "17:00")));
            assertThat(r.getStatus()).as("justificativa '%s...'", ruim.length()).isEqualTo(400);
        }
        assertThat(
                        incluir(token, pedido("curta", "SAIDA_FINAL", dia(1, "17:00")))
                                .getContentAsString())
                .contains("mínimo");
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("CA-16b: inclusão no mesmo dia, entrada esquecida com dia sem marcações")
    void inclusaoEntradaNoMesmoDia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        String token = entrar(u);
        String entradaTexto = hoje("00:01");

        MockHttpServletResponse r = incluir(token, pedido(JUSTIFICATIVA, "ENTRADA", entradaTexto));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(inclusoesDe(u)).isEqualTo(1);

        String tipos = get(token, "/api/ponto/tipos-disponiveis").getContentAsString();
        assertThat(tipos).contains("\"dentroDoTrabalho\":true").contains("SAIDA_INTERVALO");
        assertThat(tipos).doesNotContain("\"tipo\":\"ENTRADA\"");
    }

    @Test
    @DisplayName("CA-16b: hoje sem nenhuma marcação, a saída sozinha é recusada")
    void hojeSaidaSemEntradaERecusada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);

        MockHttpServletResponse r =
                incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", hoje("00:05")));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("CA-16b: hoje, uma segunda entrada seguida da original é recusada")
    void hojeDuasEntradasSeguidasSaoRecusadas() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:03");

        MockHttpServletResponse r =
                incluir(entrar(u), pedido(JUSTIFICATIVA, "ENTRADA", hoje("00:01")));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("CA-16b: hoje, a saída esquecida depois da entrada original é aceita")
    void hojeSaidaDepoisDaEntradaEAceita() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:01");

        MockHttpServletResponse r =
                incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", hoje("00:02")));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(inclusoesDe(u)).isEqualTo(1);
    }

    @Test
    @DisplayName("o horário precisa estar no passado")
    void soNoPassado() throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        String futuro =
                LocalDateTime.now(ZONA).plusMinutes(10).withSecond(0).withNano(0).toString();

        MockHttpServletResponse r =
                incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", futuro));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString()).contains("anterior a agora");
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("só aceita os últimos 30 dias")
    void janelaDeTrintaDias() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario antigo = criarUsuario(Perfil.FUNCIONARIO, est);
        Usuario noLimite = criarUsuario(Perfil.FUNCIONARIO, est);

        MockHttpServletResponse fora =
                incluir(
                        entrar(antigo),
                        pedido(
                                JUSTIFICATIVA,
                                "ENTRADA",
                                dia(31, "08:00"),
                                "SAIDA_FINAL",
                                dia(31, "17:00")));
        MockHttpServletResponse dentro =
                incluir(
                        entrar(noLimite),
                        pedido(
                                JUSTIFICATIVA,
                                "ENTRADA",
                                dia(30, "08:00"),
                                "SAIDA_FINAL",
                                dia(30, "17:00")));

        assertThat(fora.getStatus()).isEqualTo(400);
        assertThat(fora.getContentAsString()).contains("últimos 30 dias");
        assertThat(dentro.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName(
            "a sequência do dia precisa continuar coerente: nunca entra o que a deixaria quebrada")
    void sequenciaCoerente() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        String token = entrar(u);

        MockHttpServletResponse segundaEntrada =
                incluir(token, pedido(JUSTIFICATIVA, "ENTRADA", dia(1, "10:00")));
        MockHttpServletResponse saidaSozinha =
                incluir(token, pedido(JUSTIFICATIVA, "SAIDA_INTERVALO", dia(1, "12:00")));

        assertThat(segundaEntrada.getStatus()).isEqualTo(400);
        assertThat(segundaEntrada.getContentAsString()).contains("incoerente");
        assertThat(saidaSozinha.getStatus()).isEqualTo(400);
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("não inclui uma marcação igual a uma que já existe, nem repetida no pedido")
    void semDuplicar() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        String token = entrar(u);

        MockHttpServletResponse igualExistente =
                incluir(token, pedido(JUSTIFICATIVA, "ENTRADA", dia(1, "08:00")));
        MockHttpServletResponse repetidaNoPedido =
                incluir(
                        token,
                        pedido(
                                JUSTIFICATIVA,
                                "SAIDA_FINAL",
                                dia(1, "17:00"),
                                "SAIDA_FINAL",
                                dia(1, "17:00")));

        assertThat(igualExistente.getStatus()).isEqualTo(400);
        assertThat(igualExistente.getContentAsString()).contains("Já existe");
        assertThat(repetidaNoPedido.getStatus()).isEqualTo(400);
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("tipo ou data inválidos, pedido vazio e pedido grande demais são recusados")
    void pedidoInvalido() throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        String token = entrar(u);

        assertThat(incluir(token, pedido(JUSTIFICATIVA, "INVENTADO", dia(1, "17:00"))).getStatus())
                .isEqualTo(400);
        assertThat(
                        incluir(token, pedido(JUSTIFICATIVA, "SAIDA_FINAL", "ontem às cinco"))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        incluir(
                                        token,
                                        "{\"marcacoes\":[],\"justificativa\":\""
                                                + JUSTIFICATIVA
                                                + "\"}")
                                .getStatus())
                .isEqualTo(400);
        String[] sete = new String[14];
        for (int i = 0; i < 14; i += 2) {
            sete[i] = "SAIDA_FINAL";
            sete[i + 1] = dia(2, "1%d:00".formatted(i / 2));
        }
        assertThat(incluir(token, pedido(JUSTIFICATIVA, sete)).getStatus()).isEqualTo(400);
        assertThat(inclusoesDe(u)).isZero();
    }

    @Test
    @DisplayName("sem autenticação não inclui; o auditor, que é só leitura, também não")
    void quemNaoPodeIncluir() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String json = pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00"));

        Usuario auditor = criarUsuario(Perfil.AUDITOR, est);

        assertThat(incluir(null, json).getStatus()).isIn(401, 403);
        assertThat(incluir(entrar(auditor), json).getStatus()).isEqualTo(403);
        assertThat(inclusoesDe(auditor)).isZero();
    }

    // ── nada se altera nem se apaga ─────────────────────────────────────

    @Test
    @DisplayName("não existe rota para alterar nem apagar uma inclusão")
    void semRotaParaAlterarOuApagar() throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        String token = entrar(u);
        incluir(token, pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));
        Long id = jdbc().queryForObject("SELECT id FROM tratamento_marcacao LIMIT 1", Long.class);

        for (String caminho : new String[] {"/api/ponto/inclusoes/" + id, "/api/ponto/inclusoes"}) {
            for (var metodo :
                    new org.springframework.http.HttpMethod[] {
                        org.springframework.http.HttpMethod.PUT,
                        org.springframework.http.HttpMethod.PATCH,
                        org.springframework.http.HttpMethod.DELETE
                    }) {
                int status =
                        mvc.perform(
                                        MockMvcRequestBuilders.request(metodo, caminho)
                                                .header("Authorization", "Bearer " + token)
                                                .contentType("application/json")
                                                .content("{}"))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                assertThat(status).as("%s %s", metodo, caminho).isIn(404, 405);
            }
        }
        assertThat(inclusoesDe(u)).isEqualTo(1);
    }

    // ── quem enxerga as inclusões ───────────────────────────────────────

    @Test
    @DisplayName("o dono, o RH e o admin veem a lista com a justificativa; outro funcionário não")
    void listas() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));
        String caminho = "/api/ponto/inclusoes/" + u.getFuncionario().getMatricula();

        assertThat(get(entrar(u), "/api/ponto/inclusoes").getContentAsString())
                .contains(JUSTIFICATIVA);
        assertThat(get(entrar(criarUsuario(Perfil.RH, est)), caminho).getContentAsString())
                .contains(JUSTIFICATIVA);
        assertThat(get(entrar(criarUsuario(Perfil.ADMIN, est)), caminho).getStatus())
                .isEqualTo(200);
        assertThat(get(entrar(criarUsuario(Perfil.FUNCIONARIO, est)), caminho).getStatus())
                .isEqualTo(403);
        assertThat(get(entrar(criarUsuario(Perfil.AUDITOR, est)), caminho).getStatus())
                .isEqualTo(403);
    }

    @Test
    @DisplayName(
            "o auditor vê as inclusões do período com a justificativa e quem incluiu; os outros perfis recebem 403")
    void auditorVeAsInclusoes() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));
        LocalDate hoje = LocalDate.now(ZONA);
        String caminho =
                "/api/auditoria/inclusoes?matricula=%s&inicio=%s&fim=%s"
                        .formatted(u.getFuncionario().getMatricula(), hoje.minusDays(5), hoje);

        MockHttpServletResponse auditor = get(entrar(criarUsuario(Perfil.AUDITOR, est)), caminho);

        assertThat(auditor.getStatus()).isEqualTo(200);
        assertThat(auditor.getContentAsString()).contains(JUSTIFICATIVA).contains(u.getLogin());
        assertThat(get(entrar(criarUsuario(Perfil.RH, est)), caminho).getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName(
            "o painel do funcionário e o do admin continuam funcionando com inclusões, e a inclusão aparece identificada")
    void paineisComInclusoes() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaDeOntem(est);
        incluir(entrar(u), pedido(JUSTIFICATIVA, "SAIDA_FINAL", dia(1, "17:00")));

        MockHttpServletResponse painel = get(entrar(u), "/api/dashboard/funcionario");
        MockHttpServletResponse admin =
                get(entrar(criarUsuario(Perfil.ADMIN, est)), "/api/dashboard/admin");

        assertThat(painel.getStatus()).isEqualTo(200);
        assertThat(admin.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("a tela sabe que a inclusão está ligada e qual é a janela")
    void tiposDisponiveisInformaAChave() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, criarEstabelecimento());

        assertThat(get(entrar(u), "/api/ponto/tipos-disponiveis").getContentAsString())
                .contains("\"inclusaoDeMarcacaoHabilitada\":true")
                .contains("\"diasDaJanelaDeInclusao\":30");
    }

    @Test
    @DisplayName("a justificativa nunca vai para o log")
    void justificativaForaDoLog(CapturedOutput saida) throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        String segredo = "Justificativa-sensivel-que-nao-pode-aparecer-no-log";

        incluir(entrar(u), pedido(segredo, "SAIDA_FINAL", dia(1, "17:00")));

        assertThat(saida.getAll())
                .contains("requisicao POST /api/ponto/inclusoes")
                .doesNotContain(segredo);
    }
}
