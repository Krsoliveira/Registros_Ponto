package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * A API grava e devolve a carga semanal com casas decimais (42,5 = 42h30). A migração é conferida
 * em {@link MigracaoCargaDecimalTest}.
 */
class CargaSemanalComDecimaisTest extends IntegracaoBase {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    @Autowired private DataSource fonte;

    // ── API ─────────────────────────────────────────────────────

    @Test
    @DisplayName("a carga 42,5 é gravada, devolvida como 42.5 e vira a vigência do dia")
    void apiGravaEDevolveDecimal() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions resposta = trocarCarga(token, alvo, "42.5");

        assertThat(resposta.andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(resposta.andReturn().getResponse().getContentAsString())
                .contains("\"cargaHorariaSemanal\":42.5");
        BigDecimal gravada =
                new JdbcTemplate(fonte)
                        .queryForObject(
                                "SELECT carga_horaria_semanal FROM jornada_funcionario"
                                        + " WHERE funcionario_id = ? AND vigente_desde = ?",
                                BigDecimal.class,
                                alvo.getFuncionario().getId(),
                                java.sql.Date.valueOf(LocalDate.now(SAO_PAULO)));
        assertThat(gravada).isEqualByComparingTo("42.5");
    }

    @Test
    @DisplayName("mais de duas casas decimais é recusado com 400 e nada muda")
    void apiRecusaMaisDeDuasCasas() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        Integer antes = vigencias(alvo);

        ResultActions resposta = trocarCarga(token, alvo, "42.555");

        assertThat(resposta.andReturn().getResponse().getStatus()).isEqualTo(400);
        assertThat(vigencias(alvo)).isEqualTo(antes);
    }

    @Test
    @DisplayName("a carga inteira continua saindo sem casas: 44, não 44.00")
    void apiDevolveInteiroSemCasas() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions resposta = trocarCarga(token, alvo, "36");

        assertThat(resposta.andReturn().getResponse().getContentAsString())
                .contains("\"cargaHorariaSemanal\":36,");
    }

    @Test
    @DisplayName("o cadastro aceita 37,75 e a vigência inicial guarda o mesmo valor")
    void cadastroComDecimal() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        String matricula = "DEC" + System.nanoTime() % 1_000_000_000L;
        String corpo =
                ("{\"matricula\":\"%s\",\"nome\":\"Pessoa Teste\",\"turno\":\"Comercial\","
                                + "\"cargaHorariaSemanal\":37.75,\"senha\":\"Senha-nova-1\",\"cpf\":\"%s\"}")
                        .formatted(matricula, CpfsDeTeste.proximo());

        ResultActions resposta = enviar(token, "/api/funcionarios", corpo);

        assertThat(resposta.andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(resposta.andReturn().getResponse().getContentAsString())
                .contains("\"cargaHorariaSemanal\":37.75");
        assertThat(
                        new JdbcTemplate(fonte)
                                .queryForObject(
                                        "SELECT j.carga_horaria_semanal FROM jornada_funcionario j"
                                                + " JOIN funcionarios f ON f.id = j.funcionario_id"
                                                + " WHERE f.matricula = ?",
                                        BigDecimal.class,
                                        matricula))
                .isEqualByComparingTo("37.75");
    }

    @Test
    @DisplayName("a carga agendada com decimal aparece como a próxima, sem mudar a de hoje")
    void proximaCargaComDecimal() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String amanha = LocalDate.now(SAO_PAULO).plusDays(1).toString();

        ResultActions resposta =
                substituir(
                        token,
                        "/api/funcionarios/" + alvo.getFuncionario().getId(),
                        "{\"cargaHorariaSemanal\":42.5,\"cargaVigenteDesde\":\"" + amanha + "\"}");

        assertThat(resposta.andReturn().getResponse().getContentAsString())
                .contains("\"proximaCargaHorariaSemanal\":42.5")
                .contains("\"cargaHorariaSemanal\":40,");
    }

    // ── apoio ───────────────────────────────────────────────────

    private ResultActions trocarCarga(String token, Usuario alvo, String carga) throws Exception {
        return substituir(
                token,
                "/api/funcionarios/" + alvo.getFuncionario().getId(),
                "{\"cargaHorariaSemanal\":" + carga + "}");
    }

    private Integer vigencias(Usuario alvo) {
        return new JdbcTemplate(fonte)
                .queryForObject(
                        "SELECT count(*) FROM jornada_funcionario WHERE funcionario_id = ?",
                        Integer.class,
                        alvo.getFuncionario().getId());
    }
}
