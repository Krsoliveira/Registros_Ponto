package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.VerificacaoCadeiaServico;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Uma marcação desconsiderada continua no banco, intacta, mas deixa de contar: horas, banco de
 * horas, pendências, tipos disponíveis do dia e o painel de pontos abertos. As desconsiderações são
 * inseridas direto no banco (como o papel da aplicação faria): a API que as cria vem depois.
 */
@TestPropertySource(properties = "app.tratamento.inclusao-pelo-funcionario=true")
class DesconsideracaoNoCalculoTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String MOTIVO = "Marcou o tipo errado por engano";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private DataSource fonte;
    @Autowired private VerificacaoCadeiaServico verificacaoDaCadeia;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonte);
    }

    private long idDaMarcacao(Usuario u, String tipo) {
        return jdbc().queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao = ?"
                                + " ORDER BY id DESC LIMIT 1",
                        Long.class,
                        u.getFuncionario().getId(),
                        tipo);
    }

    private void desconsiderarMarcacao(Usuario alvo, long registroId) {
        Usuario autor = criarUsuario(Perfil.ADMIN);
        jdbc().update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, registro_ponto_id, motivo,"
                                + " instante_registro, ator_usuario_id, ator_login)"
                                + " VALUES (gen_random_uuid(), ?, ?, ?, now(), ?, ?)",
                        alvo.getFuncionario().getId(),
                        registroId,
                        MOTIVO,
                        autor.getId(),
                        autor.getLogin());
    }

    private JsonNode json(String token, String caminho) throws Exception {
        return JSON.readTree(
                consultar(token, caminho).andReturn().getResponse().getContentAsString());
    }

    private String resumoDosUltimosDias(String token) {
        LocalDate hoje = LocalDate.now(ZONA);
        return "/api/ponto/resumo?filtro=custom&dataInicio=%s&dataFim=%s"
                .formatted(hoje.minusDays(3), hoje);
    }

    // ── horas e banco de horas ──────────────────────────────────────────

    @Test
    @DisplayName("desconsiderar a saída e o retorno por engano devolve as horas certas do dia")
    void horasEBancoDeHoras() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_INTERVALO", 1, "08:10");
        semearMarcacaoEm(u.getFuncionario(), est, "RETORNO_INTERVALO", 1, "08:20");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        String token = entrar(u);
        assertThat(json(token, resumoDosUltimosDias(token)).get("totalHoras").asDouble())
                .isEqualTo(8.83);

        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_INTERVALO"));
        desconsiderarMarcacao(u, idDaMarcacao(u, "RETORNO_INTERVALO"));

        assertThat(json(token, resumoDosUltimosDias(token)).get("totalHoras").asDouble())
                .isEqualTo(9.0);
        assertThat(json(token, "/api/banco-horas").get("totalTrabalhado").asDouble())
                .isEqualTo(9.0);
    }

    @Test
    @DisplayName("#203: desconsiderar o primeiro dia não adia o início do banco de horas")
    void inicioDoBancoNaoMuda() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        u.getFuncionario().setPrimeiroDiaDeTrabalho(LocalDate.now(ZONA).minusDays(30));
        funcionarios.save(u.getFuncionario());
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 10, "08:00");
        long primeiraEntrada = idDaMarcacao(u, "ENTRADA");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 10, "17:00");
        long primeiraSaida = idDaMarcacao(u, "SAIDA_FINAL");
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 2, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 2, "17:00");
        String token = entrar(u);
        double esperado = json(token, "/api/banco-horas").get("totalEsperado").asDouble();

        desconsiderarMarcacao(u, primeiraEntrada);
        desconsiderarMarcacao(u, primeiraSaida);

        JsonNode banco = json(token, "/api/banco-horas");
        assertThat(banco.get("totalEsperado").asDouble()).isEqualTo(esperado);
        assertThat(banco.get("totalTrabalhado").asDouble()).isEqualTo(9.0);

        desconsiderarMarcacao(u, idDaMarcacao(u, "ENTRADA"));
        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_FINAL"));

        JsonNode semNada = json(token, "/api/banco-horas");
        assertThat(semNada.get("totalEsperado").asDouble()).isEqualTo(esperado);
        assertThat(semNada.get("totalTrabalhado").asDouble()).isZero();
    }

    // ── pendências ──────────────────────────────────────────────────────

    @Test
    @DisplayName("desconsiderar a saída do dia faz a entrada voltar a aparecer sem par")
    void pendencias() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        String token = entrar(u);
        assertThat(json(token, "/api/ponto/pendencias")).isEmpty();

        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_FINAL"));

        assertThat(json(token, "/api/ponto/pendencias").toString()).contains("ENTRADA_SEM_SAIDA");
    }

    // ── tipos disponíveis do dia ────────────────────────────────────────

    @Test
    @DisplayName("a saída de intervalo desconsiderada deixa de ser a última marcação do dia")
    void tiposDisponiveis() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:01");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_INTERVALO", 0, "00:02");
        String token = entrar(u);
        assertThat(json(token, "/api/ponto/tipos-disponiveis").get("tipos").toString())
                .contains("RETORNO_INTERVALO")
                .doesNotContain("SAIDA_FINAL");

        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_INTERVALO"));

        assertThat(json(token, "/api/ponto/tipos-disponiveis").get("tipos").toString())
                .contains("SAIDA_FINAL")
                .doesNotContain("RETORNO_INTERVALO");
    }

    // ── painel: pontos abertos ──────────────────────────────────────────

    @Test
    @DisplayName("a saída final desconsiderada reabre o ponto no painel de pontos abertos")
    void pontosAbertosNoPainel() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:01");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 0, "00:02");
        long abertosAntes = pontosAbertos(admin);

        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_FINAL"));

        assertThat(pontosAbertos(admin)).isEqualTo(abertosAntes + 1);
    }

    // ── a inclusão também pode ser desconsiderada ───────────────────────

    @Test
    @DisplayName("uma inclusão desconsiderada deixa de contar, como a marcação original")
    void inclusaoDesconsiderada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        String token = entrar(u);
        String ontem = LocalDate.now(ZONA).minusDays(1).atTime(17, 0).toString();
        enviar(
                        token,
                        "/api/ponto/inclusoes",
                        "{\"marcacoes\":[{\"tipoMarcacao\":\"SAIDA_FINAL\",\"dataHora\":\"%s\"}],"
                                        .formatted(ontem)
                                + "\"justificativa\":\"Esqueci de bater a saída ontem\"}")
                .andReturn();
        assertThat(json(token, "/api/ponto/pendencias")).isEmpty();
        long inclusaoId =
                jdbc().queryForObject(
                                "SELECT id FROM tratamento_marcacao WHERE funcionario_id = ?",
                                Long.class,
                                u.getFuncionario().getId());
        Usuario autor = criarUsuario(Perfil.ADMIN);

        jdbc().update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, tratamento_id, motivo,"
                                + " instante_registro, ator_usuario_id, ator_login)"
                                + " VALUES (gen_random_uuid(), ?, ?, ?, now(), ?, ?)",
                        u.getFuncionario().getId(),
                        inclusaoId,
                        MOTIVO,
                        autor.getId(),
                        autor.getLogin());

        assertThat(json(token, "/api/ponto/pendencias").toString()).contains("ENTRADA_SEM_SAIDA");
    }

    // ── painel do funcionário e inclusões no painel ─────────────────────

    @Test
    @DisplayName("a entrada desconsiderada não deixa o funcionário 'dentro do trabalho'")
    void dentroDoTrabalhoIgnoraADesconsiderada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:01");
        String token = entrar(u);
        assertThat(json(token, "/api/dashboard/funcionario").get("dentroDoTrabalho").asBoolean())
                .isTrue();

        desconsiderarMarcacao(u, idDaMarcacao(u, "ENTRADA"));

        assertThat(json(token, "/api/dashboard/funcionario").get("dentroDoTrabalho").asBoolean())
                .isFalse();
    }

    @Test
    @DisplayName("#194: a saída incluída fecha o ponto aberto, e desconsiderá-la o reabre")
    void pontosAbertosContamAsInclusoes() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        long antes = pontosAbertos(admin);
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:00");
        assertThat(pontosAbertos(admin)).isEqualTo(antes + 1);

        incluir(entrar(u), "SAIDA_FINAL", LocalDate.now(ZONA).atTime(0, 1));
        assertThat(pontosAbertos(admin)).isEqualTo(antes);

        desconsiderarInclusao(u, idDaInclusao(u));
        assertThat(pontosAbertos(admin)).isEqualTo(antes + 1);
    }

    // ── o funcionário não mexe no dia que o RH tratou (RN-15) ───────────

    @Test
    @DisplayName("CA-21: no dia com marcação desconsiderada a inclusão do funcionário é recusada")
    void diaTratadoRecusaInclusao() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        desconsiderarMarcacao(u, idDaMarcacao(u, "SAIDA_FINAL"));
        String token = entrar(u);
        LocalDate ontem = LocalDate.now(ZONA).minusDays(1);

        for (LocalDateTime hora : new LocalDateTime[] {ontem.atTime(17, 0), ontem.atTime(17, 1)}) {
            assertThat(incluir(token, "SAIDA_FINAL", hora)).as(hora.toString()).isEqualTo(400);
        }
        assertThat(
                        jdbc().queryForObject(
                                        "SELECT count(*) FROM tratamento_marcacao WHERE funcionario_id = ?",
                                        Long.class,
                                        u.getFuncionario().getId()))
                .isZero();
        // O bloqueio é só do dia tratado: a véspera continua aceitando inclusão.
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 2, "08:00");
        assertThat(incluir(token, "SAIDA_FINAL", ontem.minusDays(1).atTime(17, 0))).isEqualTo(200);
    }

    private long pontosAbertos(String tokenDoAdmin) throws Exception {
        return json(tokenDoAdmin, "/api/dashboard/admin")
                .get("funcionariosComPontoAberto")
                .asLong();
    }

    private int incluir(String token, String tipo, LocalDateTime hora) throws Exception {
        return enviar(
                        token,
                        "/api/ponto/inclusoes",
                        "{\"marcacoes\":[{\"tipoMarcacao\":\"%s\",\"dataHora\":\"%s\"}],"
                                        .formatted(tipo, hora)
                                + "\"justificativa\":\"Esqueci de bater a marcação\"}")
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private long idDaInclusao(Usuario u) {
        return jdbc().queryForObject(
                        "SELECT id FROM tratamento_marcacao WHERE funcionario_id = ?",
                        Long.class,
                        u.getFuncionario().getId());
    }

    private void desconsiderarInclusao(Usuario alvo, long inclusaoId) {
        Usuario autor = criarUsuario(Perfil.ADMIN);
        jdbc().update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id, tratamento_id,"
                                + " motivo, instante_registro, ator_usuario_id, ator_login)"
                                + " VALUES (gen_random_uuid(), ?, ?, ?, now(), ?, ?)",
                        alvo.getFuncionario().getId(),
                        inclusaoId,
                        MOTIVO,
                        autor.getId(),
                        autor.getLogin());
    }

    // ── a original e a cadeia de hash seguem intactas ───────────────────

    @Test
    @DisplayName("a marcação desconsiderada continua gravada e a cadeia de hash segue válida")
    void originalIntactaECadeiaValida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        String token = entrar(u);
        baterPonto(token, "ENTRADA").andReturn();
        long id = idDaMarcacao(u, "ENTRADA");
        String hashAntes =
                jdbc().queryForObject(
                                "SELECT hash FROM registros_ponto WHERE id = ?", String.class, id);

        desconsiderarMarcacao(u, id);

        assertThat(
                        jdbc().queryForObject(
                                        "SELECT hash FROM registros_ponto WHERE id = ?",
                                        String.class,
                                        id))
                .isEqualTo(hashAntes);
        assertThat(verificacaoDaCadeia.verificar(est.getId()).isValida()).isTrue();
    }
}
