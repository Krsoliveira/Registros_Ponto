package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.ConsultaDeMarcacoesParaTratar;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;

/**
 * A leitura que o RH usa para escolher o que tratar (5f-1): quem lê, o que vê e o que nunca sai na
 * resposta. Ela nunca vai além do que o próprio tratamento aceita.
 */
@TestPropertySource(properties = "app.tratamento.desconsideracao-pelo-rh=true")
class MarcacoesParaTratarApiTest extends IntegracaoBase {

    private static final String ROTA = "/api/ponto/tratamentos";
    private static final String MOTIVO = "Marcou o tipo errado por engano";
    private static final int DIAS_DA_JANELA = 30;
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    @Autowired private DataSource fonte;
    @MockitoSpyBean private ConsultaDeMarcacoesParaTratar consulta;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonte);
    }

    private Usuario funcionarioCom(int diasAtras, String... tiposEHoras) {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        for (String item : tiposEHoras) {
            String[] partes = item.split(" ");
            semearMarcacaoEm(u.getFuncionario(), est, partes[0], diasAtras, partes[1]);
        }
        return u;
    }

    private long idDaMarcacao(Usuario u, String tipo) {
        return jdbc().queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao = ?",
                        Long.class,
                        u.getFuncionario().getId(),
                        tipo);
    }

    private String ler(String token, String matricula, int statusEsperado) throws Exception {
        var resposta =
                consultar(token, ROTA + "/marcacoes?matricula=" + matricula)
                        .andReturn()
                        .getResponse();
        assertThat(resposta.getStatus()).isEqualTo(statusEsperado);
        return resposta.getContentAsString();
    }

    private static String matriculaDe(Usuario u) {
        return u.getFuncionario().getMatricula();
    }

    private String rh() throws Exception {
        return entrar(criarUsuario(Perfil.RH));
    }

    @Test
    @DisplayName(
            "o RH e o administrador leem as marcações de outra pessoa, sem NSR, hash nem local")
    void rhEAdminLeem() throws Exception {
        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00", "SAIDA_FINAL 17:00");
        long id = idDaMarcacao(alvo, "ENTRADA");

        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            String corpo = ler(entrar(criarUsuario(perfil)), matriculaDe(alvo), 200);

            assertThat(corpo)
                    .as(perfil.name())
                    .contains("\"id\":" + id, "\"origem\":\"REGISTRO\"")
                    .contains("\"tipoMarcacao\":\"ENTRADA\"", "\"tipoLabel\":\"Entrada\"")
                    .contains("\"tipoMarcacao\":\"SAIDA_FINAL\"")
                    .contains("\"desconsiderada\":false", "\"motivoDaDesconsideracao\":null")
                    .doesNotContain("nsr", "hash", "latitude", "longitude", "nomeLocal");
        }
    }

    @Test
    @DisplayName("funcionário, auditor e RH sem a permissão recebem 403")
    void semPermissao() throws Exception {
        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00");
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String recurso = "/api/permissoes/recursos/TRATAR_MARCACAO";

        ler(entrar(criarUsuario(Perfil.FUNCIONARIO)), matriculaDe(alvo), 403);
        ler(entrar(criarUsuario(Perfil.AUDITOR)), matriculaDe(alvo), 403);
        substituir(admin, recurso, "{\"perfis\":[\"ADMIN\"]}");
        try {
            ler(rh(), matriculaDe(alvo), 403);
        } finally {
            substituir(admin, recurso, "{\"perfis\":[\"ADMIN\",\"RH\"]}");
        }
        exigirNegado(consultar(null, ROTA + "/marcacoes?matricula=" + matriculaDe(alvo)));
    }

    @Test
    @DisplayName("ninguém lê para tratar as próprias marcações, nem a conta sem funcionário")
    void propriasEContaSemFuncionario() throws Exception {
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN}) {
            Estabelecimento est = criarEstabelecimento();
            Usuario eu = criarUsuario(perfil, est);
            semearMarcacaoEm(eu.getFuncionario(), est, "ENTRADA", 1, "08:00");

            ler(entrar(eu), matriculaDe(eu), 403);
        }

        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00");
        Usuario conta = criarUsuario(Perfil.RH);
        conta.setFuncionario(null);
        usuarios.save(conta);
        ler(entrar(conta), matriculaDe(alvo), 403);
    }

    @Test
    @DisplayName(
            "só entram os últimos 30 dias, a mais recente primeiro, e só do funcionário pedido")
    void janelaOrdemEIsolamento() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", DIAS_DA_JANELA + 1, "08:00");
        semearMarcacaoEm(alvo.getFuncionario(), est, "SAIDA_INTERVALO", DIAS_DA_JANELA, "12:00");
        semearMarcacaoEm(alvo.getFuncionario(), est, "RETORNO_INTERVALO", 2, "13:00");
        Usuario outro = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(outro.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");

        String corpo = ler(rh(), matriculaDe(alvo), 200);

        assertThat(corpo)
                .contains("\"tipoMarcacao\":\"SAIDA_INTERVALO\"")
                .contains("\"tipoMarcacao\":\"RETORNO_INTERVALO\"")
                .doesNotContain("\"tipoMarcacao\":\"ENTRADA\"")
                .doesNotContain("SAIDA_FINAL");
        assertThat(corpo.indexOf("RETORNO_INTERVALO")).isLessThan(corpo.indexOf("SAIDA_INTERVALO"));
    }

    @Test
    @DisplayName("a marcação desconsiderada continua na lista, marcada e com o motivo")
    void desconsideradaApareceMarcada() throws Exception {
        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00");
        long id = idDaMarcacao(alvo, "ENTRADA");
        String token = rh();
        String pedido =
                "{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],\"motivo\":\"%s\"}"
                        .formatted(matriculaDe(alvo), id, MOTIVO);
        assertThat(enviar(token, ROTA, pedido).andReturn().getResponse().getStatus())
                .isEqualTo(200);

        String corpo = ler(token, matriculaDe(alvo), 200);

        assertThat(corpo)
                .contains("\"id\":" + id, "\"desconsiderada\":true")
                .contains("\"motivoDaDesconsideracao\":\"" + MOTIVO + "\"");
    }

    @Test
    @DisplayName("a marcação incluída vem com a origem INCLUSAO, sem a justificativa, e é tratável")
    void incluidaPodeSerTratada() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00");
        String token = rh();
        String ontem = LocalDate.now(ZoneId.of("America/Sao_Paulo")).minusDays(1).toString();
        String justificativa = "Sentinela da justificativa da inclusao";
        String incluir =
                ("{\"matricula\":\"%s\",\"incluir\":["
                                + "{\"tipoMarcacao\":\"ENTRADA\",\"dataHora\":\"%sT08:00\"},"
                                + "{\"tipoMarcacao\":\"SAIDA_FINAL\",\"dataHora\":\"%sT17:00\"}],"
                                + "\"motivo\":\"%s\"}")
                        .formatted(matriculaDe(alvo), ontem, ontem, justificativa);
        assertThat(tratar(token, incluir)).isEqualTo(200);
        long entrada = idDaInclusao(alvo, "ENTRADA");
        long saida = idDaInclusao(alvo, "SAIDA_FINAL");

        assertThat(ler(token, matriculaDe(alvo), 200))
                .contains("\"id\":" + entrada + ",\"origem\":\"INCLUSAO\"")
                .contains("\"id\":" + saida + ",\"origem\":\"INCLUSAO\"")
                .doesNotContain("justificativa", justificativa);

        // Os dois juntos: tirar só um deixaria o dia incompleto.
        String desconsiderar =
                ("{\"matricula\":\"%s\",\"desconsiderar\":["
                                + "{\"origem\":\"INCLUSAO\",\"id\":%d},"
                                + "{\"origem\":\"INCLUSAO\",\"id\":%d}],\"motivo\":\"%s\"}")
                        .formatted(matriculaDe(alvo), entrada, saida, MOTIVO);
        assertThat(tratar(token, desconsiderar)).isEqualTo(200);

        assertThat(ler(token, matriculaDe(alvo), 200))
                .contains("\"id\":" + entrada + ",\"origem\":\"INCLUSAO\"")
                .contains("\"desconsiderada\":true");
        var pagina =
                consultar(
                                token,
                                ROTA
                                        + "/marcacoes?matricula="
                                        + matriculaDe(alvo)
                                        + "&pagina=1&tamanho=1")
                        .andReturn()
                        .getResponse();
        assertThat(pagina.getHeader("X-Total-Count")).isEqualTo("3");
        assertThat(pagina.getContentAsString())
                .contains(
                        "\"id\":" + entrada, "\"origem\":\"INCLUSAO\"", "\"desconsiderada\":true");
    }

    private long idDaInclusao(Usuario u, String tipo) {
        return jdbc().queryForObject(
                        "SELECT id FROM tratamento_marcacao WHERE funcionario_id = ? AND tipo_marcacao = ?",
                        Long.class,
                        u.getFuncionario().getId(),
                        tipo);
    }

    @Test
    @DisplayName("um tratamento gravado no meio da leitura não duplica a marcação")
    void tratamentoNoMeioDaLeitura() throws Exception {
        Usuario alvo = funcionarioCom(1, "ENTRADA 08:00");
        long id = idDaMarcacao(alvo, "ENTRADA");
        String token = rh();
        String pedido =
                "{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],\"motivo\":\"%s\"}"
                        .formatted(matriculaDe(alvo), id, MOTIVO);
        // Outro pedido grava depois que a transação de leitura estabeleceu seu snapshot.
        doAnswer(
                        chamada -> {
                            int status =
                                    CompletableFuture.supplyAsync(() -> tratar(token, pedido))
                                            .get(10, TimeUnit.SECONDS);
                            assertThat(status).isEqualTo(200);
                            return chamada.callRealMethod();
                        })
                .when(consulta)
                .pagina(any(), any(), any(), any());

        String corpo = ler(token, matriculaDe(alvo), 200);

        assertThat(corpo.split("\"id\":" + id + ",", -1)).hasSize(2);
        assertThat(corpo).contains("\"desconsiderada\":false");
    }

    @Test
    @DisplayName("mais de 300 marcações ficam acessíveis, com total e sem duplicação")
    void paginaAlemDoLimiteAntigo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        Usuario autor = criarUsuario(Perfil.RH);
        String token = entrar(autor);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 3, "08:00");
        long original = idDaMarcacao(alvo, "ENTRADA");
        String pedido =
                "{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],\"motivo\":\"%s\"}"
                        .formatted(matriculaDe(alvo), original, MOTIVO);
        assertThat(tratar(token, pedido)).isEqualTo(200);
        jdbc().update(
                        """
                        INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao, nsr,
                            estabelecimento_id, cpf, instante_marcacao, instante_gravacao, fuso_minutos,
                            hash, hash_anterior, versao_hash, origem)
                        SELECT ?, h, 'ENTRADA', n + 1, ?, ?, h AT TIME ZONE 'America/Sao_Paulo',
                            h AT TIME ZONE 'America/Sao_Paulo', -180, repeat('a', 64), repeat('0', 64), 1, 'NOVA'
                        FROM (SELECT n, CAST(? AS timestamp) + n * interval '1 second' AS h
                              FROM generate_series(1, 305) n) dados
                        """,
                        alvo.getFuncionario().getId(),
                        est.getId(),
                        alvo.getFuncionario().getCpf(),
                        LocalDate.now(ZONA).minusDays(2).atStartOfDay());
        String base = ROTA + "/marcacoes?matricula=" + matriculaDe(alvo);
        var json = new JsonMapper();
        var vistos = new HashSet<String>();
        for (int pagina = 0; pagina < 4; pagina++) {
            var resposta =
                    consultar(token, base + "&pagina=" + pagina + "&tamanho=100")
                            .andReturn()
                            .getResponse();
            assertThat(resposta.getStatus()).isEqualTo(200);
            assertThat(resposta.getHeader("X-Total-Count")).isEqualTo("306");
            json.readTree(resposta.getContentAsString())
                    .forEach(m ->
                            assertThat(
                                            vistos.add(
                                                    m.get("origem").asText()
                                                            + ":"
                                                            + m.get("id").asLong()))
                                    .isTrue());
            if (pagina == 3) {
                assertThat(resposta.getContentAsString())
                        .contains("\"desconsiderada\":true", MOTIVO);
            }
        }
        assertThat(vistos).hasSize(306);
        assertThat(json.readTree(ler(token, matriculaDe(alvo), 200)).size()).isEqualTo(300);
        var teto = consultar(token, base + "&pagina=-1&tamanho=9999").andReturn().getResponse();
        assertThat(json.readTree(teto.getContentAsString()).size()).isEqualTo(300);
        var vazia = consultar(token, base + "&pagina=4&tamanho=100").andReturn().getResponse();
        assertThat(vazia.getContentAsString()).isEqualTo("[]");
        assertThat(vazia.getHeader("X-Total-Count")).isEqualTo("306");
    }

    private int tratar(String token, String corpo) {
        try {
            return enviar(token, ROTA, corpo).andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("matrícula inexistente, com caractere de controle ou ausente dá 400 sem repeti-la")
    void matriculaInvalida() throws Exception {
        String token = rh();

        assertThat(ler(token, "NAO-EXISTE-9", 400)).doesNotContain("NAO-EXISTE-9");
        // Com param(), o NUL chega de verdade ao servidor; na URL ele viraria o texto "%00".
        var comNul =
                mvc.perform(
                                comToken(
                                        get(ROTA + "/marcacoes").param("matricula", "A\u0000B"),
                                        token))
                        .andReturn()
                        .getResponse();
        assertThat(comNul.getStatus()).isEqualTo(400);
        assertThat(consultar(token, ROTA + "/marcacoes").andReturn().getResponse().getStatus())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("o painel do funcionário avisa que o tratamento está ligado")
    void tratamentoHabilitadoNoPainel() throws Exception {
        String corpo =
                consultar(entrar(criarUsuario(Perfil.RH)), "/api/ponto/tipos-disponiveis")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(corpo).contains("\"tratamentoDeMarcacaoHabilitado\":true");
    }
}
