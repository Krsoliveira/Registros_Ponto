package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.EspelhoServico;
import com.app.registro_ponto.servico.JornadaServico;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

class FeriasApiTest extends IntegracaoBase {
    private static final ObjectMapper JSON = new ObjectMapper();
    @Autowired private Clock relogio;
    @Autowired private JornadaServico jornada;
    @Autowired private EspelhoServico espelho;
    @Autowired private DataSource fonte;
    @Autowired private ConexaoDoDono dono;

    private LocalDate hoje() {
        return LocalDate.now(relogio);
    }

    private static MockHttpServletResponse resposta(ResultActions r) throws Exception {
        return r.andReturn().getResponse();
    }

    private static String corpo(long id, LocalDate inicio, LocalDate fim) {
        return "{\"funcionarioId\":%d,\"inicio\":\"%s\",\"fim\":\"%s\"}".formatted(id, inicio, fim);
    }

    private long criar(String token, long id, LocalDate inicio, LocalDate fim) throws Exception {
        var r = resposta(enviar(token, "/api/ferias", corpo(id, inicio, fim)));
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return JSON.readTree(r.getContentAsString()).get("id").asLong();
    }

    @Test
    void permitePontoSinalizaNoEspelhoERhEPermiteRetorno() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String funcionario = entrar(alvo);
        String rh = entrar(criarUsuario(Perfil.RH));
        long id = alvo.getFuncionario().getId();
        long periodo = criar(rh, id, hoje(), hoje().plusDays(2));

        var tipos = resposta(consultar(funcionario, "/api/ponto/tipos-disponiveis"));
        assertThat(tipos.getContentAsString()).contains("\"feriasAte\":\"" + hoje().plusDays(2));
        assertThat(JSON.readTree(tipos.getContentAsString()).get("tipos").size()).isPositive();
        assertThat(resposta(baterPonto(funcionario, "ENTRADA")).getStatus()).isEqualTo(200);
        var dias = jornada.diasDe(alvo.getFuncionario(), hoje(), hoje().plusDays(3));
        assertThat(
                        CalculoDaJornada.horasNoDia(
                                jornada.vigenciasDe(alvo.getFuncionario()), hoje(), dias))
                .isZero();
        assertThat(
                        espelho.montar(alvo.getFuncionario().getMatricula(), YearMonth.from(hoje()))
                                .dias())
                .anyMatch(d ->
                        d.data().equals(hoje())
                                && d.avisos().contains("Férias")
                                && d.avisos().contains("Trabalho durante férias"));
        var ocorrencias = resposta(consultar(rh, "/api/ferias/ocorrencias?funcionarioId=" + id));
        assertThat(ocorrencias.getStatus()).isEqualTo(200);
        var ocorrencia = JSON.readTree(ocorrencias.getContentAsString()).get(0);
        assertThat(ocorrencia.get("data").asText()).isEqualTo(hoje().toString());
        assertThat(ocorrencia.get("marcacoes").asLong()).isEqualTo(1);

        String cancelar =
                "{\"efetivoDesde\":\"%s\",\"motivo\":\"RETORNO_ANTECIPADO\"}"
                        .formatted(hoje().plusDays(1));
        assertThat(
                        resposta(enviar(rh, "/api/ferias/" + periodo + "/cancelamento", cancelar))
                                .getStatus())
                .isEqualTo(200);
        assertThat(
                        resposta(enviar(rh, "/api/ferias/" + periodo + "/cancelamento", cancelar))
                                .getStatus())
                .isEqualTo(400);
        assertThat(jornada.feriasAte(id, hoje())).isPresent();
        assertThat(jornada.feriasAte(id, hoje().plusDays(1))).isEmpty();
    }

    @Test
    void validaDatasSobreposicaoERegistroExistente() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));
        long id = alvo.getFuncionario().getId();
        criar(rh, id, hoje().plusDays(3), hoje().plusDays(6));
        for (String pedido :
                List.of(
                        corpo(id, hoje().plusDays(6), hoje().plusDays(8)),
                        corpo(id, hoje().minusDays(1), hoje()),
                        corpo(id, hoje().plusDays(2), hoje().plusDays(1)))) {
            assertThat(resposta(enviar(rh, "/api/ferias", pedido)).getStatus()).isEqualTo(400);
        }
        String funcionario = entrar(alvo);
        assertThat(resposta(baterPonto(funcionario, "ENTRADA")).getStatus()).isEqualTo(200);
        assertThat(resposta(enviar(rh, "/api/ferias", corpo(id, hoje(), hoje()))).getStatus())
                .isEqualTo(400);
    }

    @Test
    void somenteRhEAdminComPermissaoGerenciam() throws Exception {
        long id = criarUsuario(Perfil.FUNCIONARIO).getFuncionario().getId();
        String pedido = corpo(id, hoje().plusDays(1), hoje().plusDays(2));
        for (Perfil perfil : List.of(Perfil.FUNCIONARIO, Perfil.AUDITOR)) {
            String token = entrar(criarUsuario(perfil));
            exigirNegado(enviar(token, "/api/ferias", pedido));
            exigirNegado(consultar(token, "/api/ferias?funcionarioId=" + id));
            exigirNegado(consultar(token, "/api/ferias/ocorrencias?funcionarioId=" + id));
        }
        exigirNegado(enviar(null, "/api/ferias", pedido));
        criar(entrar(criarUsuario(Perfil.ADMIN)), id, hoje().plusDays(1), hoje().plusDays(2));
    }

    @Test
    void cadastroEMarcacaoSimultaneosPreservamRegistro() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String funcionario = entrar(alvo);
        String rh = entrar(criarUsuario(Perfil.RH));
        String pedido = corpo(alvo.getFuncionario().getId(), hoje(), hoje());
        var largada = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var ferias =
                    pool.submit(() -> {
                        largada.await();
                        return resposta(enviar(rh, "/api/ferias", pedido)).getStatus();
                    });
            var ponto =
                    pool.submit(() -> {
                        largada.await();
                        return resposta(baterPonto(funcionario, "ENTRADA")).getStatus();
                    });
            largada.countDown();
            assertThat(ponto.get()).isEqualTo(200);
            assertThat(ferias.get()).isIn(200, 400);
        }
    }

    @Test
    void periodoECancelamentoSaoImutaveisNoBanco() throws Exception {
        long id =
                criar(
                        entrar(criarUsuario(Perfil.RH)),
                        criarUsuario(Perfil.FUNCIONARIO).getFuncionario().getId(),
                        hoje(),
                        hoje().plusDays(2));
        String token = entrar(criarUsuario(Perfil.ADMIN));
        String cancelar =
                "{\"efetivoDesde\":\"%s\",\"motivo\":\"CORRECAO_CADASTRAL\"}".formatted(hoje());
        assertThat(
                        resposta(enviar(token, "/api/ferias/" + id + "/cancelamento", cancelar))
                                .getStatus())
                .isEqualTo(200);
        JdbcTemplate app = new JdbcTemplate(fonte);
        for (String sql :
                List.of(
                        "UPDATE ferias_periodo SET fim = fim WHERE id = ?",
                        "DELETE FROM ferias_periodo WHERE id = ?",
                        "UPDATE ferias_cancelamento SET motivo = motivo WHERE ferias_id = ?",
                        "DELETE FROM ferias_cancelamento WHERE ferias_id = ?")) {
            assertThatThrownBy(() -> app.update(sql, id))
                    .rootCause()
                    .hasMessageContaining("permission denied");
            assertThatThrownBy(() -> dono.jdbc().update(sql, id))
                    .rootCause()
                    .hasMessageContaining("imutavel");
        }
    }
}
