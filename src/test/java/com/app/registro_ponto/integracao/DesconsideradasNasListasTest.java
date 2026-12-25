package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * O que o RH desconsiderou continua nas listas, marcado e com o motivo (CA-17, CA-18), e nunca
 * volta para o cálculo.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "app.tratamento.desconsideracao-pelo-rh=true")
class DesconsideradasNasListasTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MOTIVO_ORIGINAL = "SentinelaOriginalDesconsiderada";
    private static final String MOTIVO_INCLUSAO = "SentinelaInclusaoDesconsiderada";

    @Autowired private DataSource fonte;

    private Usuario alvo;
    private String dia;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonte);
    }

    private JsonNode ler(String token, String caminho) throws Exception {
        return JSON.readTree(
                consultar(token, caminho).andReturn().getResponse().getContentAsString());
    }

    private long idDaEntrada() {
        return jdbc().queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao"
                                + " = 'ENTRADA'",
                        Long.class,
                        alvo.getFuncionario().getId());
    }

    private JsonNode substituir(String token, String origem, long id, String hora, String motivo)
            throws Exception {
        String corpo =
                ("{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"%s\",\"id\":%d}],"
                                + "\"incluir\":[{\"tipoMarcacao\":\"ENTRADA\",\"dataHora\":\"%sT%s\"}],"
                                + "\"motivo\":\"%s\"}")
                        .formatted(
                                alvo.getFuncionario().getMatricula(),
                                origem,
                                id,
                                dia,
                                hora,
                                motivo);
        var resposta = enviar(token, "/api/ponto/tratamentos", corpo).andReturn().getResponse();
        assertThat(resposta.getStatus()).as(resposta.getContentAsString()).isEqualTo(200);
        return JSON.readTree(resposta.getContentAsString());
    }

    /** Dia com a entrada das 07:10 trocada por 08:00, e esta trocada por 08:30. */
    private void prepararDiaTratado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        dia = LocalDate.now(ZONA).minusDays(2).toString();
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 2, "07:10");
        semearMarcacaoEm(alvo.getFuncionario(), est, "SAIDA_FINAL", 2, "17:00");
        String rh = entrar(criarUsuario(Perfil.RH));
        JsonNode primeira = substituir(rh, "REGISTRO", idDaEntrada(), "08:00", MOTIVO_ORIGINAL);
        long incluida = primeira.get("incluidas").get(0).get("id").asLong();
        substituir(rh, "INCLUSAO", incluida, "08:30", MOTIVO_INCLUSAO);
    }

    private static JsonNode porTipoEHora(JsonNode lista, String tipo, String hora) {
        for (JsonNode item : lista) {
            if (item.get("tipoMarcacao").asText().equals(tipo)
                    && item.get("hora").asText().equals(hora)) {
                return item;
            }
        }
        throw new AssertionError("Não achei " + tipo + " " + hora + " em " + lista);
    }

    @Test
    @DisplayName("o histórico do funcionário mostra a original desconsiderada, com o motivo")
    void historico(CapturedOutput saida) throws Exception {
        prepararDiaTratado();

        JsonNode historico = ler(entrar(alvo), "/api/ponto/registros");

        JsonNode original = porTipoEHora(historico, "ENTRADA", "07:10");
        assertThat(original.get("desconsiderada").asBoolean()).isTrue();
        assertThat(original.get("motivoDaDesconsideracao").asText()).isEqualTo(MOTIVO_ORIGINAL);
        JsonNode saidaFinal = porTipoEHora(historico, "SAIDA_FINAL", "17:00");
        assertThat(saidaFinal.get("desconsiderada").asBoolean()).isFalse();
        assertThat(saidaFinal.get("motivoDaDesconsideracao").isNull()).isTrue();
        assertThat(saida.getAll()).doesNotContain(MOTIVO_ORIGINAL).doesNotContain(MOTIVO_INCLUSAO);
    }

    @Test
    @DisplayName("o resumo mostra as desconsideradas e continua calculando só com as que contam")
    void resumo() throws Exception {
        prepararDiaTratado();
        LocalDate hoje = LocalDate.now(ZONA);

        JsonNode resumo =
                ler(
                        entrar(alvo),
                        "/api/ponto/resumo?filtro=custom&dataInicio=%s&dataFim=%s"
                                .formatted(hoje.minusDays(3), hoje));

        JsonNode registros = resumo.get("registros");
        assertThat(registros).hasSize(4);
        assertThat(porTipoEHora(registros, "ENTRADA", "07:10").get("desconsiderada").asBoolean())
                .isTrue();
        assertThat(
                        porTipoEHora(registros, "ENTRADA", "08:00")
                                .get("motivoDaDesconsideracao")
                                .asText())
                .isEqualTo(MOTIVO_INCLUSAO);
        assertThat(porTipoEHora(registros, "ENTRADA", "08:30").get("desconsiderada").asBoolean())
                .isFalse();
        assertThat(resumo.get("totalHoras").asDouble()).isEqualTo(8.5);
        assertThat(resumo.get("pendencias")).isEmpty();
    }

    @Test
    @DisplayName("a lista de inclusões marca a incluída que o RH desconsiderou depois")
    void inclusoes() throws Exception {
        prepararDiaTratado();

        JsonNode lista = ler(entrar(alvo), "/api/ponto/inclusoes");

        assertThat(lista).hasSize(2);
        assertThat(porTipoEHora(lista, "ENTRADA", "08:00").get("desconsiderada").asBoolean())
                .isTrue();
        assertThat(porTipoEHora(lista, "ENTRADA", "08:00").get("motivoDaDesconsideracao").asText())
                .isEqualTo(MOTIVO_INCLUSAO);
        assertThat(porTipoEHora(lista, "ENTRADA", "08:30").get("desconsiderada").asBoolean())
                .isFalse();
    }

    @Test
    @DisplayName("a auditoria devolve as desconsideradas, marcadas e com o motivo")
    void auditoria() throws Exception {
        prepararDiaTratado();
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));
        String periodo =
                "matricula=%s&inicio=%s&fim=%s"
                        .formatted(alvo.getFuncionario().getMatricula(), dia, dia);

        JsonNode marcacoes = ler(auditor, "/api/auditoria/marcacoes?" + periodo).get("itens");
        JsonNode inclusoes = ler(auditor, "/api/auditoria/inclusoes?" + periodo).get("itens");

        assertThat(marcacoes).hasSize(2);
        for (JsonNode m : marcacoes) {
            boolean entrada = m.get("tipoMarcacao").asText().equals("ENTRADA");
            assertThat(m.get("desconsiderada").asBoolean()).isEqualTo(entrada);
            if (entrada) {
                assertThat(m.get("motivoDaDesconsideracao").asText()).isEqualTo(MOTIVO_ORIGINAL);
            }
        }
        assertThat(inclusoes).hasSize(2);
        long marcadas = 0;
        for (JsonNode i : inclusoes) {
            if (i.get("desconsiderada").asBoolean()) {
                marcadas++;
                assertThat(i.get("motivoDaDesconsideracao").asText()).isEqualTo(MOTIVO_INCLUSAO);
            }
        }
        assertThat(marcadas).isEqualTo(1);
    }

    @Test
    @DisplayName("o histórico recente do painel mostra as desconsideradas, e as horas não mudam")
    void painelDoFuncionario() throws Exception {
        prepararDiaTratado();

        JsonNode painel = ler(entrar(alvo), "/api/dashboard/funcionario");

        JsonNode historico = painel.get("historicoRecente");
        assertThat(historico).hasSize(4);
        assertThat(porTipoEHora(historico, "ENTRADA", "07:10").get("desconsiderada").asBoolean())
                .isTrue();
        assertThat(
                        porTipoEHora(historico, "ENTRADA", "08:00")
                                .get("motivoDaDesconsideracao")
                                .asText())
                .isEqualTo(MOTIVO_INCLUSAO);
        assertThat(porTipoEHora(historico, "ENTRADA", "08:30").get("desconsiderada").asBoolean())
                .isFalse();
        // Mais recente primeiro, e só as 08:30 e a saída contam nas horas do dia.
        assertThat(painel.get("horasPorDia").toString()).contains("8.5");
    }

    @Test
    @DisplayName("quem não foi tratado vê as listas como antes: nada desconsiderado")
    void semTratamento() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario outro = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(outro.getFuncionario(), est, "ENTRADA", 2, "08:00");
        prepararDiaTratado();

        JsonNode historico = ler(entrar(outro), "/api/ponto/registros");

        assertThat(historico).hasSize(1);
        assertThat(historico.get(0).get("desconsiderada").asBoolean()).isFalse();
        assertThat(historico.get(0).get("motivoDaDesconsideracao").isNull()).isTrue();
    }
}
