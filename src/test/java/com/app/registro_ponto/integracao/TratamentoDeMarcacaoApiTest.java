package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** A API que desconsidera marcações: quem pode, o que é recusado e o que fica gravado. */
@TestPropertySource(properties = "app.tratamento.desconsideracao-pelo-rh=true")
class TratamentoDeMarcacaoApiTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String ROTA = "/api/ponto/tratamentos";
    private static final String MOTIVO = "Marcou o tipo errado por engano";

    @Autowired private DataSource fonte;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonte);
    }

    /** Funcionário com as marcações ("TIPO HH:mm") de um dia; sem itens, dia vazio. */
    private Usuario funcionarioCom(int diasAtras, String... tiposEHoras) {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        for (String item : tiposEHoras) {
            String[] partes = item.split(" ");
            semearMarcacaoEm(u.getFuncionario(), est, partes[0], diasAtras, partes[1]);
        }
        return u;
    }

    /** Uma entrada sem saída: desconsiderá-la não piora o dia. */
    private Usuario comEntradaSolta() {
        return funcionarioCom(1, "ENTRADA 08:00");
    }

    private long idDaMarcacao(Usuario u, String tipo) {
        return jdbc().queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao = ?",
                        Long.class,
                        u.getFuncionario().getId(),
                        tipo);
    }

    /** Uma entrada incluída ontem, direto no banco, como o papel da aplicação faria. */
    private long incluirEntrada(Usuario u) {
        Usuario autor = criarUsuario(Perfil.ADMIN);
        return jdbc().queryForObject(
                        "INSERT INTO tratamento_marcacao (funcionario_id, estabelecimento_id,"
                                + " tipo_marcacao, instante_declarado, fuso_minutos, hora_declarada,"
                                + " justificativa, instante_registro, ator_usuario_id, ator_login)"
                                + " SELECT ?, ?, 'ENTRADA', (t.h + interval '3 hours') AT TIME ZONE 'UTC',"
                                + " -180, t.h, 'Esqueci de bater a entrada', now(), ?, ?"
                                + " FROM (SELECT CAST(? AS timestamp) AS h) t RETURNING id",
                        Long.class,
                        u.getFuncionario().getId(),
                        u.getFuncionario().getEstabelecimento().getId(),
                        autor.getId(),
                        autor.getLogin(),
                        LocalDate.now(ZONA).minusDays(1) + " 08:00");
    }

    private static String alvos(String origem, long... ids) {
        return Arrays.stream(ids)
                .mapToObj(id -> "{\"origem\":\"%s\",\"id\":%d}".formatted(origem, id))
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String pedido(Usuario alvo, String desconsiderar, String motivo) {
        return "{\"matricula\":\"%s\",\"desconsiderar\":%s,\"motivo\":\"%s\"}"
                .formatted(alvo.getFuncionario().getMatricula(), desconsiderar, motivo);
    }

    private String pedidoDaEntrada(Usuario alvo) {
        return pedido(alvo, alvos("REGISTRO", idDaMarcacao(alvo, "ENTRADA")), MOTIVO);
    }

    private int tratar(String token, String corpo) throws Exception {
        return enviar(token, ROTA, corpo).andReturn().getResponse().getStatus();
    }

    private String rh() throws Exception {
        return entrar(criarUsuario(Perfil.RH));
    }

    private long gravadas(Usuario alvo) {
        return jdbc().queryForObject(
                        "SELECT count(*) FROM desconsideracao_marcacao WHERE funcionario_id = ?",
                        Long.class,
                        alvo.getFuncionario().getId());
    }

    private List<String> eventos(Usuario alvo) {
        return jdbc().queryForList(
                        "SELECT ator_login || ' ' || detalhe FROM evento_arp"
                                + " WHERE tipo = 'MARCACAO_DESCONSIDERADA' AND funcionario_id = ?",
                        String.class,
                        alvo.getFuncionario().getId());
    }

    // ── quem pode ───────────────────────────────────────────────────────

    @Test
    @DisplayName("o RH e o administrador tratam marcação de outra pessoa")
    void rhEAdminTratam() throws Exception {
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            Usuario alvo = comEntradaSolta();
            long id = idDaMarcacao(alvo, "ENTRADA");

            String corpo =
                    enviar(entrar(criarUsuario(perfil)), ROTA, pedidoDaEntrada(alvo))
                            .andReturn()
                            .getResponse()
                            .getContentAsString();

            assertThat(corpo)
                    .contains("\"pedidoId\":", "\"origem\":\"REGISTRO\"", "\"id\":" + id)
                    .contains("\"tipoMarcacao\":\"ENTRADA\"")
                    .doesNotContain(MOTIVO);
            assertThat(gravadas(alvo)).as(perfil.name()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("funcionário, auditor e RH sem a permissão recebem 403 e nada é gravado")
    void semPermissao() throws Exception {
        Usuario alvo = comEntradaSolta();
        String corpo = pedidoDaEntrada(alvo);
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String recurso = "/api/permissoes/recursos/TRATAR_MARCACAO";

        assertThat(tratar(entrar(criarUsuario(Perfil.FUNCIONARIO)), corpo)).isEqualTo(403);
        assertThat(tratar(entrar(criarUsuario(Perfil.AUDITOR)), corpo)).isEqualTo(403);
        substituir(admin, recurso, "{\"perfis\":[\"ADMIN\"]}");
        try {
            assertThat(tratar(rh(), corpo)).isEqualTo(403);
        } finally {
            substituir(admin, recurso, "{\"perfis\":[\"ADMIN\",\"RH\"]}");
        }

        assertThat(gravadas(alvo)).isZero();
        assertThat(eventos(alvo)).isEmpty();
    }

    @Test
    @DisplayName("ninguém trata as próprias marcações")
    void propriasMarcacoes() throws Exception {
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            Estabelecimento est = criarEstabelecimento();
            Usuario eu = criarUsuario(perfil, est);
            semearMarcacaoEm(eu.getFuncionario(), est, "ENTRADA", 1, "08:00");

            assertThat(tratar(entrar(eu), pedidoDaEntrada(eu))).as(perfil.name()).isEqualTo(403);

            assertThat(gravadas(eu)).isZero();
        }
    }

    @Test
    @DisplayName("#204: conta sem funcionário vinculado não trata marcação de ninguém")
    void contaSemFuncionario() throws Exception {
        Usuario alvo = comEntradaSolta();
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            Usuario conta = criarUsuario(perfil);
            conta.setFuncionario(null);
            usuarios.save(conta);

            assertThat(tratar(entrar(conta), pedidoDaEntrada(alvo)))
                    .as(perfil.name())
                    .isEqualTo(403);
        }

        assertThat(gravadas(alvo)).isZero();
        assertThat(eventos(alvo)).isEmpty();
    }

    // ── o que é recusado ────────────────────────────────────────────────

    @Test
    @DisplayName("a marcação já desconsiderada não é desconsiderada de novo, original ou incluída")
    void umaDesconsideracaoPorMarcacao() throws Exception {
        String token = rh();
        Usuario alvo = comEntradaSolta();
        String original = pedidoDaEntrada(alvo);
        Usuario comInclusao = funcionarioCom(1);
        String incluida =
                pedido(comInclusao, alvos("INCLUSAO", incluirEntrada(comInclusao)), MOTIVO);

        for (String corpo : new String[] {original, incluida}) {
            assertThat(tratar(token, corpo)).isEqualTo(200);
            assertThat(tratar(token, corpo)).isEqualTo(400);
        }

        assertThat(gravadas(alvo)).isEqualTo(1);
        assertThat(gravadas(comInclusao)).isEqualTo(1);
    }

    @Test
    @DisplayName("o motivo tem de 10 a 500 caracteres")
    void motivo() throws Exception {
        String token = rh();
        String cincoEmojis = "\uD83D\uDE00".repeat(5);
        String soEspacosNaoSeparaveis = "\u00a0".repeat(12);
        String comNulo = "Marcou o tipo \\u0000 errado";
        for (String invalido :
                new String[] {
                    "123456789",
                    "x".repeat(501),
                    "         x        ",
                    cincoEmojis,
                    soEspacosNaoSeparaveis,
                    comNulo
                }) {
            Usuario alvo = comEntradaSolta();
            long id = idDaMarcacao(alvo, "ENTRADA");

            assertThat(tratar(token, pedido(alvo, alvos("REGISTRO", id), invalido))).isEqualTo(400);
            assertThat(gravadas(alvo)).isZero();
        }
        for (String noLimite :
                new String[] {"1234567890", "x".repeat(500), "a" + "\uD83D\uDE00".repeat(499)}) {
            Usuario alvo = comEntradaSolta();
            long id = idDaMarcacao(alvo, "ENTRADA");

            assertThat(tratar(token, pedido(alvo, alvos("REGISTRO", id), noLimite))).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("aceita no limite de 30 dias e recusa o dia anterior")
    void janela() throws Exception {
        String token = rh();
        Usuario noLimite = funcionarioCom(30, "ENTRADA 08:00");
        Usuario fora = funcionarioCom(31, "ENTRADA 08:00");

        assertThat(tratar(token, pedidoDaEntrada(noLimite))).isEqualTo(200);
        assertThat(tratar(token, pedidoDaEntrada(fora))).isEqualTo(400);
        assertThat(gravadas(fora)).isZero();
    }

    @Test
    @DisplayName("não deixa o dia incompleto: uma de um par é recusada, o par inteiro é aceito")
    void diaNaoPiora() throws Exception {
        String token = rh();
        Usuario alvo =
                funcionarioCom(
                        1,
                        "ENTRADA 08:00",
                        "SAIDA_INTERVALO 12:00",
                        "RETORNO_INTERVALO 13:00",
                        "SAIDA_FINAL 17:00");
        long saida = idDaMarcacao(alvo, "SAIDA_INTERVALO");
        long retorno = idDaMarcacao(alvo, "RETORNO_INTERVALO");

        assertThat(tratar(token, pedido(alvo, alvos("REGISTRO", saida), MOTIVO))).isEqualTo(400);
        assertThat(gravadas(alvo)).isZero();

        assertThat(tratar(token, pedido(alvo, alvos("REGISTRO", saida, retorno), MOTIVO)))
                .isEqualTo(200);
        assertThat(gravadas(alvo)).isEqualTo(2);
        assertThat(eventos(alvo)).hasSize(2);
    }

    @Test
    @DisplayName("hoje, com a saída final batida, tirar só a saída é recusado")
    void diaDeHojeEncerradoNaoPerdeASaida() throws Exception {
        Usuario alvo =
                funcionarioCom(
                        0,
                        "ENTRADA 00:01",
                        "SAIDA_INTERVALO 00:02",
                        "RETORNO_INTERVALO 00:03",
                        "SAIDA_FINAL 00:04");
        long saida = idDaMarcacao(alvo, "SAIDA_FINAL");

        assertThat(tratar(rh(), pedido(alvo, alvos("REGISTRO", saida), MOTIVO))).isEqualTo(400);

        assertThat(gravadas(alvo)).isZero();
    }

    @Test
    @DisplayName("um dia que piora derruba o pedido que também alcança outro dia")
    void doisDias() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 2, "08:00");
        semearMarcacaoEm(alvo.getFuncionario(), est, "RETORNO_INTERVALO", 1, "08:00");
        semearMarcacaoEm(alvo.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        long soltaDeAnteontem = idDaMarcacao(alvo, "ENTRADA");
        long saidaDeOntem = idDaMarcacao(alvo, "SAIDA_FINAL");

        String corpo = pedido(alvo, alvos("REGISTRO", soltaDeAnteontem, saidaDeOntem), MOTIVO);

        assertThat(tratar(rh(), corpo)).isEqualTo(400);
        assertThat(gravadas(alvo)).isZero();
    }

    @Test
    @DisplayName("dois pedidos simultâneos, cada um válido sozinho, não deixam o dia incompleto")
    void simultaneosEmAlvosDiferentes() throws Exception {
        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00", "ENTRADA 09:00", "SAIDA_FINAL 17:00");
        List<Long> entradas =
                jdbc().queryForList(
                                "SELECT id FROM registros_ponto WHERE funcionario_id = ?"
                                        + " AND tipo_marcacao = 'ENTRADA' ORDER BY id",
                                Long.class,
                                alvo.getFuncionario().getId());

        List<Integer> respostas =
                aoMesmoTempo(
                        pedido(alvo, alvos("REGISTRO", entradas.get(0)), MOTIVO),
                        pedido(alvo, alvos("REGISTRO", entradas.get(1)), MOTIVO));

        assertThat(respostas).containsExactlyInAnyOrder(200, 400);
        assertThat(gravadas(alvo)).isEqualTo(1);
    }

    private List<Integer> aoMesmoTempo(String um, String outro) throws Exception {
        List<String> tokens = List.of(rh(), rh());
        List<String> corpos = List.of(um, outro);
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> pendentes =
                    Stream.of(0, 1)
                            .map(i ->
                                    pool.submit(() -> {
                                        largada.await();
                                        return tratar(tokens.get(i), corpos.get(i));
                                    }))
                            .toList();
            largada.countDown();
            return List.of(pendentes.get(0).get(), pendentes.get(1).get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("um alvo de outra pessoa derruba o pedido inteiro")
    void tudoOuNada() throws Exception {
        String token = rh();
        Usuario alvo = comEntradaSolta();
        Usuario outro = comEntradaSolta();
        long dele = idDaMarcacao(alvo, "ENTRADA");
        long alheio = idDaMarcacao(outro, "ENTRADA");

        assertThat(tratar(token, pedido(alvo, alvos("REGISTRO", dele, alheio), MOTIVO)))
                .isEqualTo(400);
        long inclusaoAlheia = incluirEntrada(outro);
        assertThat(tratar(token, pedido(alvo, alvos("INCLUSAO", inclusaoAlheia), MOTIVO)))
                .isEqualTo(400);

        assertThat(gravadas(alvo)).isZero();
        assertThat(gravadas(outro)).isZero();
        assertThat(eventos(alvo)).isEmpty();
    }

    @Test
    @DisplayName("corpo sem alvo, repetido, com origem errada, com inclusão ou grande demais é 400")
    void corposInvalidos() throws Exception {
        String token = rh();
        Usuario alvo = comEntradaSolta();
        long id = idDaMarcacao(alvo, "ENTRADA");
        String matricula = alvo.getFuncionario().getMatricula();

        List<String> invalidos =
                Stream.of(
                                pedido(alvo, "[]", MOTIVO),
                                pedido(alvo, "null", MOTIVO),
                                pedido(alvo, "[null]", MOTIVO),
                                pedido(alvo, alvos("REGISTRO", id, id), MOTIVO),
                                pedido(alvo, alvos("OUTRA", id), MOTIVO),
                                pedido(alvo, alvos("REGISTRO", 1, 2, 3, 4, 5, 6, 7), MOTIVO),
                                pedido(alvo, alvos("REGISTRO", Long.MAX_VALUE), MOTIVO),
                                pedido(alvo, alvos("INCLUSAO", Long.MAX_VALUE), MOTIVO),
                                pedido(alvo, alvos("REGISTRO", id), MOTIVO)
                                        .replace(matricula, "IT\\u0000"),
                                ("{\"matricula\":\"%s\",\"desconsiderar\":%s,\"incluir\":[{}],"
                                                + "\"motivo\":\"%s\"}")
                                        .formatted(matricula, alvos("REGISTRO", id), MOTIVO),
                                "{\"desconsiderar\":%s,\"motivo\":\"%s\"}"
                                        .formatted(alvos("REGISTRO", id), MOTIVO))
                        .toList();

        for (String corpo : invalidos) {
            assertThat(tratar(token, corpo)).as(corpo).isEqualTo(400);
        }
        assertThat(gravadas(alvo)).isZero();
    }

    @Test
    @DisplayName("#205: campo desconhecido, id como texto ou decimal e tipo trocado dão 400")
    void corpoRigido() throws Exception {
        String token = rh();
        Usuario alvo = comEntradaSolta();
        long id = idDaMarcacao(alvo, "ENTRADA");
        String matricula = alvo.getFuncionario().getMatricula();
        String valido = pedidoDaEntrada(alvo);
        List<String> invalidos =
                List.of(
                        valido.replace("\"desconsiderar\"", "\"desconsiderat\""),
                        valido.replace("}]", ",\"extra\":1}]"),
                        valido.replaceFirst("\\}$", ",\"inclusoes\":[]}"),
                        valido.replace("\"id\":" + id, "\"id\":\"" + id + "\""),
                        valido.replace("\"id\":" + id, "\"id\":" + id + ".9"),
                        valido.replace("\"id\":" + id, "\"id\":" + id + ".0"),
                        valido.replace("\"" + matricula + "\"", "123"),
                        valido.replace("\"" + MOTIVO + "\"", "12345678901"),
                        "[]",
                        "\"texto\"",
                        "null");

        for (String corpo : invalidos) {
            assertThat(tratar(token, corpo)).as(corpo).isEqualTo(400);
        }
        assertThat(gravadas(alvo)).isZero();
        assertThat(tratar(token, valido)).isEqualTo(200);
    }

    // ── o que fica gravado ──────────────────────────────────────────────

    @Test
    @DisplayName("a trilha guarda quem tratou e o alvo, nunca o motivo")
    void trilha() throws Exception {
        Usuario quem = criarUsuario(Perfil.RH);
        Usuario alvo = comEntradaSolta();

        assertThat(tratar(entrar(quem), pedidoDaEntrada(alvo))).isEqualTo(200);

        assertThat(eventos(alvo))
                .singleElement()
                .asString()
                .startsWith(quem.getLogin() + " ")
                .contains("origem=REGISTRO", "tipo=ENTRADA", "pedido=")
                .doesNotContain(MOTIVO);
    }

    @Test
    @DisplayName("dois pedidos simultâneos sobre a mesma marcação deixam uma desconsideração")
    void simultaneos() throws Exception {
        Usuario alvo = comEntradaSolta();
        String corpo = pedidoDaEntrada(alvo);
        assertThat(aoMesmoTempo(corpo, corpo)).containsExactlyInAnyOrder(200, 400);

        assertThat(gravadas(alvo)).isEqualTo(1);
        assertThat(eventos(alvo)).hasSize(1);
    }
}
