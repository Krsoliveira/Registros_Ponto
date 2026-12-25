package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.dominio.PadraoDeJornada;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.JornadaFuncionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;

/**
 * Declaração de período em escala (#171): dois dias úteis vazios viram oito inclusões, o dia que já
 * tem marcação é pulado e os outros do intervalo continuam. A escala é do estabelecimento do
 * funcionário e o pedido é gravado sob o bloqueio da linha dele.
 */
@TestPropertySource(properties = "app.tratamento.inclusao-pelo-funcionario=true")
class DeclaracaoDePeriodoApiTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String JUSTIFICATIVA =
            "Esqueci de marcar o período inteiro porque estava em atendimento externo";
    private static final DateTimeFormatter FMT_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String PERIODO = "/api/ponto/inclusoes/periodo";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();
    private static final int RODADAS_DE_CONCORRENCIA = 10;
    private static final int DIAS_DE_ADMISSAO_ATRAS = 60;

    @Test
    @DisplayName("CA-01/CA-02: dois dias úteis geram oito inclusões e o dia já marcado é ignorado")
    void periodoEDiaJaMarcado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        List<LocalDate> dias = doisDiasUteisRecentes();
        LocalDate inicio = dias.get(0);
        LocalDate fim = dias.get(1);

        Usuario vazio = funcionarioAdmitidoHaTempo(est);
        JsonNode cheio = declarar(entrar(vazio), escala, inicio, fim);
        assertThat(cheio.get("inclusoes").asInt()).isEqualTo(8);
        assertThat(cheio.get("diasPreenchidos")).hasSize(2);
        assertThat(cheio.get("diasIgnorados")).isEmpty();
        assertThat(listar(entrar(vazio))).hasSize(8);

        Usuario ocupado = funcionarioAdmitidoHaTempo(est);
        int diasAtras = (int) ChronoUnit.DAYS.between(fim, LocalDate.now(ZONA));
        semearMarcacaoEm(ocupado.getFuncionario(), est, "ENTRADA", diasAtras, "09:00");

        JsonNode parcial = declarar(entrar(ocupado), escala, inicio, fim);
        assertThat(parcial.get("inclusoes").asInt()).isEqualTo(4);
        assertThat(parcial.get("diasPreenchidos")).hasSize(1);
        assertThat(parcial.get("diasIgnorados").toString()).contains(fim.format(FMT_DATA));
        assertThat(listar(entrar(ocupado))).hasSize(4);
    }

    @Autowired private DataSource fonte;
    @Autowired private JornadaFuncionarioRepositorio jornadas;

    @Test
    @DisplayName("CA-21: o dia que o RH tratou não é preenchido pela declaração")
    void diaTratadoFicaDeFora() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        List<LocalDate> dias = doisDiasUteisRecentes();
        LocalDate tratado = dias.get(1);
        int diasAtras = (int) ChronoUnit.DAYS.between(tratado, LocalDate.now(ZONA));
        Usuario u = funcionarioAdmitidoHaTempo(est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", diasAtras, "09:00");
        Usuario rh = criarUsuario(Perfil.RH);
        new JdbcTemplate(fonte)
                .update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id,"
                                + " registro_ponto_id, motivo, instante_registro, ator_usuario_id,"
                                + " ator_login) SELECT gen_random_uuid(), funcionario_id, id,"
                                + " 'Marcou o tipo errado por engano', now(), ?, ?"
                                + " FROM registros_ponto WHERE funcionario_id = ?",
                        rh.getId(),
                        rh.getLogin(),
                        u.getFuncionario().getId());

        JsonNode resultado = declarar(entrar(u), escala, dias.get(0), tratado);

        assertThat(resultado.get("inclusoes").asInt()).isEqualTo(4);
        assertThat(resultado.get("diasIgnorados").toString())
                .contains(tratado.format(FMT_DATA) + ": o RH tratou");
    }

    @Test
    @DisplayName("RN-04: fim de semana e feriado não entram, e nem são listados")
    void soDiasDeTrabalho() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate fim = LocalDate.now(ZONA).minusDays(1);
        LocalDate inicio = fim.minusDays(20);
        List<LocalDate> uteis = diasUteis(inicio, fim);

        JsonNode resultado = declarar(entrar(funcionarioAdmitidoHaTempo(est)), escala, inicio, fim);

        assertThat(resultado.get("inclusoes").asInt()).isEqualTo(4 * uteis.size());
        assertThat(resultado.get("diasPreenchidos")).hasSize(uteis.size());
        assertThat(resultado.get("diasIgnorados")).isEmpty();
    }

    @Test
    @DisplayName("RN-04: dias antes do primeiro dia de trabalho não são preenchidos")
    void antesDoPrimeiroDia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate fim = LocalDate.now(ZONA).minusDays(1);
        LocalDate inicio = fim.minusDays(20);
        LocalDate admissao = fim.minusDays(6);
        Usuario recem = funcionarioAdmitidoEm(est, admissao);

        JsonNode resultado = declarar(entrar(recem), escala, inicio, fim);

        assertThat(resultado.get("inclusoes").asInt())
                .isEqualTo(4 * diasUteis(admissao, fim).size());
    }

    @Test
    @DisplayName("entrada inválida (corpo vazio, datas nulas ou malformadas) dá 400, nunca 500")
    void entradaInvalida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        String token = entrar(funcionarioAdmitidoHaTempo(est));
        String just = "\"justificativa\":\"" + JUSTIFICATIVA + "\"";

        for (String corpo :
                List.of(
                        "{}",
                        "{" + just + "}",
                        "{\"escalaId\":%d,%s}".formatted(escala, just),
                        "{\"escalaId\":%d,\"inicio\":null,\"fim\":null,%s}".formatted(escala, just),
                        "{\"inicio\":\"2026-12-01\",\"fim\":\"2026-12-02\",%s}".formatted(just),
                        "{\"escalaId\":%d,\"inicio\":\"2026-13-45\",\"fim\":\"x\",%s}"
                                .formatted(escala, just))) {
            assertThat(enviar(token, PERIODO, corpo).andReturn().getResponse().getStatus())
                    .as(corpo)
                    .isEqualTo(400);
        }
        assertThat(listar(token)).isEmpty();
    }

    @Test
    @DisplayName("fronteira: o dia de 30 dias atrás e o fim em hoje são aceitos")
    void fronteirasDaJanela() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        String token = entrar(funcionarioAdmitidoHaTempo(est));
        LocalDate hoje = LocalDate.now(ZONA);

        assertThat(status(token, escala, hoje.minusDays(30), hoje.minusDays(30))).isEqualTo(200);
        assertThat(status(token, escala, hoje, hoje)).isEqualTo(200);
    }

    @Test
    @DisplayName("a trilha de cada inclusão aponta a escala usada e nunca traz a justificativa")
    void trilhaComAEscala() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        Usuario u = funcionarioAdmitidoHaTempo(est);
        LocalDate dia = doisDiasUteisRecentes().get(1);

        declarar(entrar(u), escala, dia, dia);

        List<String> detalhes =
                new JdbcTemplate(fonte)
                        .queryForList(
                                "SELECT detalhe FROM evento_arp WHERE ator_login = ?"
                                        + " AND tipo = 'INCLUSAO_DE_MARCACAO'",
                                String.class,
                                u.getLogin());
        assertThat(detalhes).hasSize(4);
        assertThat(detalhes).allSatisfy(d -> assertThat(d).contains(";escala=" + escala));
        assertThat(detalhes).noneMatch(d -> d.contains(JUSTIFICATIVA));
    }

    @Test
    @DisplayName("os tipos disponíveis trazem o estabelecimento do funcionário, para a tela")
    void tiposDisponiveisTrazOEstabelecimento() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String comEstabelecimento =
                consultar(
                                entrar(criarUsuario(Perfil.FUNCIONARIO, est)),
                                "/api/ponto/tipos-disponiveis")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(JSON.readTree(comEstabelecimento).get("estabelecimentoId").asLong())
                .isEqualTo(est.getId());

        String semEstabelecimento =
                consultar(
                                entrar(criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO)),
                                "/api/ponto/tipos-disponiveis")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(JSON.readTree(semEstabelecimento).get("estabelecimentoId").isNull()).isTrue();
    }

    @Test
    @DisplayName("com a linha do funcionário ocupada o pedido espera e responde 409, não 500")
    void bloqueioOcupado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        Usuario u = funcionarioAdmitidoHaTempo(est);
        String token = entrar(u);
        LocalDate dia = doisDiasUteisRecentes().get(1);

        try (Connection segura = fonte.getConnection()) {
            segura.setAutoCommit(false);
            try (PreparedStatement trava =
                    segura.prepareStatement(
                            "SELECT id FROM funcionarios WHERE id = ? FOR UPDATE")) {
                trava.setLong(1, u.getFuncionario().getId());
                trava.execute();
                assertThat(status(token, escala, dia, dia)).isEqualTo(409);
            } finally {
                segura.rollback();
            }
        }
        assertThat(listar(token)).isEmpty();
    }

    @Test
    @DisplayName("CA-03: sem nenhum dia vazio nada é gravado e o resultado lista os dias pulados")
    void nadaGravadoQuandoNenhumDiaEPreenchido() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate dia = doisDiasUteisRecentes().get(1);

        Usuario ocupado = funcionarioAdmitidoHaTempo(est);
        int diasAtras = (int) ChronoUnit.DAYS.between(dia, LocalDate.now(ZONA));
        semearMarcacaoEm(ocupado.getFuncionario(), est, "ENTRADA", diasAtras, "09:00");

        JsonNode resultado = declarar(entrar(ocupado), escala, dia, dia);

        assertThat(resultado.get("inclusoes").asInt()).isZero();
        assertThat(resultado.get("diasPreenchidos")).isEmpty();
        assertThat(resultado.get("diasIgnorados")).hasSize(1);
        assertThat(listar(entrar(ocupado))).isEmpty();
    }

    @Test
    @DisplayName("CA-04: futuro, fora da janela de 30 dias e acima de 31 dias são recusados")
    void recusaFuturoJanelaEPeriodoLongo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        String token = entrar(funcionarioAdmitidoHaTempo(est));
        LocalDate hoje = LocalDate.now(ZONA);

        assertThat(status(token, escala, hoje.plusDays(1), hoje.plusDays(1))).isEqualTo(400);
        assertThat(status(token, escala, hoje.minusDays(31), hoje.minusDays(31))).isEqualTo(400);
        assertThat(status(token, escala, hoje.minusDays(32), hoje.minusDays(1))).isEqualTo(400);
        assertThat(status(token, escala, hoje.minusDays(3), hoje.minusDays(5))).isEqualTo(400);
        assertThat(listar(token)).isEmpty();
    }

    @Test
    @DisplayName("CA-05: escala de outro estabelecimento, desativada ou inexistente é recusada")
    void escalaQueNaoServe() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long deOutro = criarEscala(criarEstabelecimento());
        long desativada = criarEscala(est);
        assertThat(
                        alterar(
                                        entrar(criarUsuario(Perfil.ADMIN)),
                                        "/api/escalas/" + desativada + "/desativar")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(204);
        String token = entrar(funcionarioAdmitidoHaTempo(est));
        LocalDate ontem = LocalDate.now(ZONA).minusDays(1);

        assertThat(status(token, deOutro, ontem, ontem)).isEqualTo(400);
        assertThat(status(token, desativada, ontem, ontem)).isEqualTo(400);
        assertThat(status(token, 999_999_999L, ontem, ontem)).isEqualTo(400);
        assertThat(listar(token)).isEmpty();
    }

    @Test
    @DisplayName("CA-06: justificativa curta é recusada e nada é gravado")
    void justificativaObrigatoria() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        String token = entrar(funcionarioAdmitidoHaTempo(est));
        LocalDate dia = doisDiasUteisRecentes().get(1);
        String curta =
                "{\"escalaId\":%d,\"inicio\":\"%s\",\"fim\":\"%s\",\"justificativa\":\"curta\"}"
                        .formatted(escala, dia, dia);

        assertThat(enviar(token, PERIODO, curta).andReturn().getResponse().getStatus())
                .isEqualTo(400);
        assertThat(listar(token)).isEmpty();
    }

    @Test
    @DisplayName("CA-07: o auditor não declara período (403, corpo válido)")
    void auditorNaoDeclara() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate ontem = LocalDate.now(ZONA).minusDays(1);

        exigirNegado(
                enviar(
                        entrar(criarUsuario(Perfil.AUDITOR, est)),
                        PERIODO,
                        pedido(escala, ontem, ontem)));
    }

    @Test
    @DisplayName("CA-08: dois pedidos simultâneos do mesmo dia gravam quatro inclusões, não oito")
    void periodoEmDobro() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate dia = doisDiasUteisRecentes().get(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 1; rodada <= RODADAS_DE_CONCORRENCIA; rodada++) {
                String token = entrar(funcionarioAdmitidoHaTempo(est));
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    respostas.add(
                            pool.submit(() -> {
                                largada.await();
                                return status(token, escala, dia, dia);
                            }));
                }
                largada.countDown();
                for (Future<Integer> resposta : respostas) {
                    assertThat(resposta.get()).as("rodada %d", rodada).isEqualTo(200);
                }
                assertThat(listar(token)).as("inclusões na rodada %d", rodada).hasSize(4);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName(
            "#149 CA-10: no 12x36 só os dias do ciclo são preenchidos, inclusive fim de semana")
    void padraoPreencheOsDiasDoCiclo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate fim = LocalDate.now(ZONA).minusDays(1);
        Usuario u = funcionarioAdmitidoHaTempo(est);
        definirPadrao(u, List.of(480, 0), fim);

        JsonNode resultado = declarar(entrar(u), escala, fim.minusDays(5), fim);

        assertThat(resultado.get("inclusoes").asInt()).isEqualTo(12);
        assertThat(resultado.get("diasPreenchidos").toString())
                .contains(fim.format(FMT_DATA), fim.minusDays(2).format(FMT_DATA))
                .doesNotContain(fim.minusDays(1).format(FMT_DATA));
        assertThat(resultado.get("diasIgnorados")).isEmpty();
    }

    @Test
    @DisplayName("#149 RN-09: o dia mais curto que a escala é pulado, com o motivo")
    void escalaMaisLongaQueODiaEPulada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        long escala = criarEscala(est);
        LocalDate fim = LocalDate.now(ZONA).minusDays(1);
        Usuario u = funcionarioAdmitidoHaTempo(est);
        definirPadrao(u, List.of(480, 240), fim);

        JsonNode resultado = declarar(entrar(u), escala, fim.minusDays(3), fim);

        assertThat(resultado.get("inclusoes").asInt()).isEqualTo(8);
        assertThat(resultado.get("diasIgnorados").toString())
                .contains(fim.minusDays(1).format(FMT_DATA) + ": a escala é mais longa")
                .contains(fim.minusDays(3).format(FMT_DATA) + ": a escala é mais longa");
    }

    /** Padrão desde sempre, gravado direto: a API só o aceita de hoje em diante. */
    private void definirPadrao(Usuario u, List<Integer> ciclo, LocalDate referencia) {
        JornadaFuncionario vigencia =
                new JornadaFuncionario(
                        u.getFuncionario().getId(),
                        BigDecimal.valueOf(40),
                        CalculoDaJornada.DESDE_SEMPRE,
                        Instant.now(),
                        "teste");
        vigencia.definirPadrao(new PadraoDeJornada(ciclo, referencia, false));
        jornadas.save(vigencia);
    }

    private Usuario funcionarioAdmitidoHaTempo(Estabelecimento est) {
        return funcionarioAdmitidoEm(est, LocalDate.now(ZONA).minusDays(DIAS_DE_ADMISSAO_ATRAS));
    }

    private Usuario funcionarioAdmitidoEm(Estabelecimento est, LocalDate primeiroDia) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        u.getFuncionario().setPrimeiroDiaDeTrabalho(primeiroDia);
        funcionarios.save(u.getFuncionario());
        return u;
    }

    private static List<LocalDate> diasUteis(LocalDate inicio, LocalDate fim) {
        List<LocalDate> dias = new ArrayList<>();
        for (LocalDate d = inicio; !d.isAfter(fim); d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() < 6 && !feriado(d)) {
                dias.add(d);
            }
        }
        return dias;
    }

    private long criarEscala(Estabelecimento est) throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN, est));
        MockHttpServletResponse criada =
                enviar(
                                admin,
                                "/api/escalas",
                                TrilhaDasEscalasTest.corpo(
                                        est.getId(),
                                        "Comercial " + SEQUENCIA.incrementAndGet(),
                                        "08:00",
                                        "12:00",
                                        "13:00",
                                        "17:00"))
                        .andReturn()
                        .getResponse();
        assertThat(criada.getStatus()).as(criada.getContentAsString()).isEqualTo(200);
        return JSON.readTree(criada.getContentAsString()).get("id").asLong();
    }

    private JsonNode declarar(String token, long escala, LocalDate inicio, LocalDate fim)
            throws Exception {
        MockHttpServletResponse resposta =
                enviar(token, PERIODO, pedido(escala, inicio, fim)).andReturn().getResponse();
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return JSON.readTree(resposta.getContentAsString());
    }

    private int status(String token, long escala, LocalDate inicio, LocalDate fim)
            throws Exception {
        return enviar(token, PERIODO, pedido(escala, inicio, fim))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private JsonNode listar(String token) throws Exception {
        MockHttpServletResponse resposta =
                consultar(token, "/api/ponto/inclusoes").andReturn().getResponse();
        assertThat(resposta.getStatus()).isEqualTo(200);
        return JSON.readTree(resposta.getContentAsString());
    }

    private static String pedido(long escala, LocalDate inicio, LocalDate fim) {
        return "{\"escalaId\":%d,\"inicio\":\"%s\",\"fim\":\"%s\",\"justificativa\":\"%s\"}"
                .formatted(escala, inicio, fim, JUSTIFICATIVA);
    }

    /** O mais antigo e o mais recente de dois dias úteis, sem outro dia útil entre eles. */
    private static List<LocalDate> doisDiasUteisRecentes() {
        LocalDate hoje = LocalDate.now(ZONA);
        LocalDate cursor = hoje.minusDays(1);
        LocalDate limite = hoje.minusDays(30);
        List<LocalDate> achados = new ArrayList<>();
        while (achados.size() < 2 && !cursor.isBefore(limite)) {
            if (cursor.getDayOfWeek().getValue() < 6 && !feriado(cursor)) {
                achados.add(cursor);
            }
            cursor = cursor.minusDays(1);
        }
        if (achados.size() < 2) {
            throw new IllegalStateException("Não há dois dias úteis nos últimos 30 dias.");
        }
        return List.of(achados.get(1), achados.get(0));
    }

    private static boolean feriado(LocalDate dia) {
        return CalendarioNacional.doAno(dia.getYear()).stream()
                .anyMatch(d -> d.tipo() == Tipo.FERIADO && d.data().equals(dia));
    }
}
