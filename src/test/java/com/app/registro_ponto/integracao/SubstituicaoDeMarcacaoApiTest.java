package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;

/** O RH substitui (desconsidera e inclui) ou só inclui: o que grava e o que recusa. */
@TestPropertySource(properties = "app.tratamento.desconsideracao-pelo-rh=true")
class SubstituicaoDeMarcacaoApiTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ROTA = "/api/ponto/tratamentos";
    private static final String MOTIVO = "Marcou a entrada no horário errado";

    @Autowired private DataSource fonte;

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

    private long primeiraDoTipo(Usuario u, String tipo) {
        return jdbc().queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao"
                                + " = ? ORDER BY hora_marcacao LIMIT 1",
                        Long.class,
                        u.getFuncionario().getId(),
                        tipo);
    }

    private static String nova(String tipo, int diasAtras, String hora) {
        return "{\"tipoMarcacao\":\"%s\",\"dataHora\":\"%sT%s\"}"
                .formatted(tipo, LocalDate.now(ZONA).minusDays(diasAtras), hora);
    }

    private static String registro(long id) {
        return "{\"origem\":\"REGISTRO\",\"id\":%d}".formatted(id);
    }

    private static String pedido(Usuario alvo, String desconsiderar, String incluir) {
        return "{\"matricula\":\"%s\",\"desconsiderar\":[%s],\"incluir\":[%s],\"motivo\":\"%s\"}"
                .formatted(alvo.getFuncionario().getMatricula(), desconsiderar, incluir, MOTIVO);
    }

    private MockHttpServletResponse tratar(String token, String corpo) throws Exception {
        return enviar(token, ROTA, corpo).andReturn().getResponse();
    }

    private String rh() throws Exception {
        return entrar(criarUsuario(Perfil.RH));
    }

    private long contar(String tabela, Usuario alvo) {
        return jdbc().queryForObject(
                        "SELECT count(*) FROM " + tabela + " WHERE funcionario_id = ?",
                        Long.class,
                        alvo.getFuncionario().getId());
    }

    private void nadaGravado(Usuario alvo) {
        assertThat(contar("desconsideracao_marcacao", alvo)).isZero();
        assertThat(contar("tratamento_marcacao", alvo)).isZero();
    }

    @Test
    @DisplayName("substituir desconsidera a errada e inclui a certa, com o mesmo pedido")
    void substituir() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 07:10", "SAIDA_FINAL 17:00");
        String token = rh();

        MockHttpServletResponse r =
                tratar(
                        token,
                        pedido(
                                alvo,
                                registro(primeiraDoTipo(alvo, "ENTRADA")),
                                nova("ENTRADA", 2, "08:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode corpo = JSON.readTree(r.getContentAsString());
        assertThat(corpo.get("desconsideradas")).hasSize(1);
        assertThat(corpo.get("incluidas")).hasSize(1);
        String pedidoId = corpo.get("pedidoId").asText();
        assertThat(
                        jdbc().queryForList(
                                        "SELECT pedido_id::text FROM desconsideracao_marcacao"
                                                + " WHERE funcionario_id = ?",
                                        String.class,
                                        alvo.getFuncionario().getId()))
                .containsExactly(pedidoId);
        assertThat(
                        jdbc().queryForList(
                                        "SELECT pedido_id::text FROM tratamento_marcacao"
                                                + " WHERE funcionario_id = ?",
                                        String.class,
                                        alvo.getFuncionario().getId()))
                .containsExactly(pedidoId);
        JsonNode banco =
                JSON.readTree(
                        consultar(entrar(alvo), "/api/banco-horas")
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(banco.get("totalTrabalhado").asDouble()).isEqualTo(9.0);
    }

    @Test
    @DisplayName("a trilha da inclusão guarda o RH e o pedido, nunca o motivo")
    void trilhaDaInclusao() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 07:10", "SAIDA_FINAL 17:00");
        Usuario quem = criarUsuario(Perfil.RH);

        MockHttpServletResponse r =
                tratar(
                        entrar(quem),
                        pedido(
                                alvo,
                                registro(primeiraDoTipo(alvo, "ENTRADA")),
                                nova("ENTRADA", 2, "08:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        String pedidoId = JSON.readTree(r.getContentAsString()).get("pedidoId").asText();
        List<String> eventos =
                jdbc().queryForList(
                                "SELECT ator_login || ' ' || detalhe FROM evento_arp"
                                        + " WHERE tipo = 'INCLUSAO_DE_MARCACAO' AND funcionario_id = ?",
                                String.class,
                                alvo.getFuncionario().getId());
        assertThat(eventos).hasSize(1);
        assertThat(eventos.get(0)).startsWith(quem.getLogin()).contains("pedido=" + pedidoId);
        assertThat(eventos.get(0)).doesNotContain(MOTIVO);
    }

    @Test
    @DisplayName("só incluir, num dia já tratado, é aceito se o dia não piora")
    void soIncluir() throws Exception {
        Usuario alvo = funcionarioCom(3, "ENTRADA 07:10", "ENTRADA 08:00", "SAIDA_FINAL 17:00");
        String token = rh();
        assertThat(
                        tratar(token, pedido(alvo, registro(primeiraDoTipo(alvo, "ENTRADA")), ""))
                                .getStatus())
                .isEqualTo(200);

        MockHttpServletResponse r =
                tratar(
                        token,
                        pedido(
                                alvo,
                                "",
                                nova("SAIDA_INTERVALO", 3, "12:00")
                                        + ","
                                        + nova("RETORNO_INTERVALO", 3, "13:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode corpo = JSON.readTree(r.getContentAsString());
        assertThat(corpo.get("desconsideradas")).isEmpty();
        assertThat(corpo.get("incluidas")).hasSize(2);
    }

    @Test
    @DisplayName("inclusão recusada não deixa a desconsideração gravada")
    void inclusaoRecusadaDerrubaTudo() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 07:10", "SAIDA_FINAL 17:00");
        long entrada = primeiraDoTipo(alvo, "ENTRADA");
        String token = rh();
        String futura = nova("ENTRADA", -1, "08:00");
        String foraDaJanela = nova("ENTRADA", 40, "08:00");
        String igual = nova("SAIDA_FINAL", 2, "17:00");
        String piora = nova("SAIDA_INTERVALO", 2, "18:00");

        for (String incluir : List.of(futura, foraDaJanela, igual, piora, "{}")) {
            assertThat(tratar(token, pedido(alvo, registro(entrada), incluir)).getStatus())
                    .as(incluir)
                    .isEqualTo(400);
        }

        nadaGravado(alvo);
    }

    @Test
    @DisplayName("a troca que deixa o dia incompleto é recusada")
    void trocaQuePioraODia() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00", "SAIDA_FINAL 17:00");

        MockHttpServletResponse r =
                tratar(
                        rh(),
                        pedido(
                                alvo,
                                registro(primeiraDoTipo(alvo, "SAIDA_FINAL")),
                                nova("ENTRADA", 2, "18:00")));

        assertThat(r.getStatus()).isEqualTo(400);
        nadaGravado(alvo);
    }

    @Test
    @DisplayName("só incluir uma entrada sem saída num dia completo também é recusado")
    void soIncluirQuePioraODia() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00", "SAIDA_FINAL 17:00");

        MockHttpServletResponse r = tratar(rh(), pedido(alvo, "", nova("ENTRADA", 2, "18:00")));

        assertThat(r.getStatus()).isEqualTo(400);
        nadaGravado(alvo);
    }

    @Test
    @DisplayName("trocar uma marcação por outra igual, ou repetir uma existente, é recusado")
    void trocaPorIgual() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00", "SAIDA_FINAL 17:00");
        String token = rh();
        long entrada = primeiraDoTipo(alvo, "ENTRADA");

        assertThat(
                        tratar(token, pedido(alvo, registro(entrada), nova("ENTRADA", 2, "08:00")))
                                .getStatus())
                .isEqualTo(400);
        assertThat(tratar(token, pedido(alvo, "", nova("SAIDA_FINAL", 2, "17:00"))).getStatus())
                .isEqualTo(400);

        nadaGravado(alvo);
    }

    @Test
    @DisplayName("#205: campo desconhecido ou tipo trocado dentro de incluir é 400")
    void corpoRigidoNoIncluir() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 07:10", "SAIDA_FINAL 17:00");
        String token = rh();
        long entrada = primeiraDoTipo(alvo, "ENTRADA");
        String dia = LocalDate.now(ZONA).minusDays(2).toString();
        String matricula = alvo.getFuncionario().getMatricula();
        List<String> itens =
                List.of(
                        "{\"tipoMarcacao\":\"ENTRADA\",\"dataHora\":\""
                                + dia
                                + "T08:00\",\"justificativa\":\"x\"}",
                        "{\"tipoMarcacao\":1,\"dataHora\":\"" + dia + "T08:00\"}",
                        "{\"tipoMarcacao\":\"ENTRADA\",\"dataHora\":20261216}",
                        "null");

        for (String item : itens) {
            assertThat(tratar(token, pedido(alvo, registro(entrada), item)).getStatus())
                    .as(item)
                    .isEqualTo(400);
        }
        String comoTexto =
                "{\"matricula\":\"%s\",\"incluir\":\"ENTRADA\",\"motivo\":\"%s\"}"
                        .formatted(matricula, MOTIVO);
        assertThat(tratar(token, comoTexto).getStatus()).isEqualTo(400);

        nadaGravado(alvo);
    }

    @Test
    @DisplayName("sem permissão, ou sem funcionário vinculado, o incluir é 403 e nada é gravado")
    void quemNaoPodeIncluir() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00", "SAIDA_FINAL 17:00");
        String corpo = pedido(alvo, "", nova("SAIDA_INTERVALO", 2, "12:00"));
        Usuario semFuncionario = criarUsuario(Perfil.ADMIN);
        semFuncionario.setFuncionario(null);
        usuarios.save(semFuncionario);

        for (Usuario quem :
                List.of(
                        criarUsuario(Perfil.FUNCIONARIO),
                        criarUsuario(Perfil.AUDITOR),
                        semFuncionario)) {
            assertThat(tratar(entrar(quem), corpo).getStatus())
                    .as(quem.getPerfil().name())
                    .isEqualTo(403);
        }

        nadaGravado(alvo);
    }

    @Test
    @DisplayName("funcionário sem cadastro completo não recebe inclusão do RH")
    void cadastroIncompleto() throws Exception {
        Usuario alvo = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);

        MockHttpServletResponse r = tratar(rh(), pedido(alvo, "", nova("ENTRADA", 2, "08:00")));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString()).startsWith("Cadastro incompleto");
        nadaGravado(alvo);
    }

    @Test
    @DisplayName("pedido vazio e mais de 6 inclusões são 400")
    void limites() throws Exception {
        Usuario alvo = funcionarioCom(2, "ENTRADA 08:00", "SAIDA_FINAL 17:00");
        String token = rh();
        String sete =
                String.join(
                        ",",
                        nova("ENTRADA", 5, "08:00"),
                        nova("SAIDA_INTERVALO", 5, "09:00"),
                        nova("RETORNO_INTERVALO", 5, "10:00"),
                        nova("SAIDA_INTERMEDIARIA", 5, "11:00"),
                        nova("RETORNO_INTERMEDIARIO", 5, "12:00"),
                        nova("SAIDA_INTERVALO", 5, "13:00"),
                        nova("RETORNO_INTERVALO", 5, "14:00"));

        assertThat(tratar(token, pedido(alvo, "", "")).getStatus()).isEqualTo(400);
        assertThat(tratar(token, pedido(alvo, "", sete)).getStatus()).isEqualTo(400);

        nadaGravado(alvo);
    }

    @Test
    @DisplayName("ninguém inclui marcação para si mesmo pelo tratamento")
    void naoIncluiParaSiMesmo() throws Exception {
        Usuario eu = criarUsuario(Perfil.RH, criarEstabelecimento());

        MockHttpServletResponse r = tratar(entrar(eu), pedido(eu, "", nova("ENTRADA", 2, "08:00")));

        assertThat(r.getStatus()).isEqualTo(403);
        nadaGravado(eu);
    }
}
