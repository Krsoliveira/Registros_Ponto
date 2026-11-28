package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** #127: marcação incompleta é avisada, nunca bloqueia, e o cálculo de horas não muda. */
class PendenciasDeMarcacaoApiTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    private MockHttpServletResponse get(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private static String ontem() {
        return LocalDate.now(ZONA).minusDays(1).toString();
    }

    @Test
    @DisplayName("entrada de ontem sem saída aparece como pendência, com dia, hora e mensagem")
    void entradaSemSaida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");

        MockHttpServletResponse r = get(entrar(u), "/api/ponto/pendencias");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains("\"dia\":\"" + ontem() + "\"")
                .contains("\"tipo\":\"ENTRADA_SEM_SAIDA\"")
                .contains("\"hora\":\"08:00\"")
                .contains("sem a saída correspondente");
    }

    @Test
    @DisplayName("saída sem entrada também é pendência")
    void saidaSemEntrada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "18:00");

        assertThat(get(entrar(u), "/api/ponto/pendencias").getContentAsString())
                .contains("SAIDA_SEM_ENTRADA")
                .contains("sem a entrada correspondente");
    }

    @Test
    @DisplayName("dia completo não tem pendência")
    void diaCompleto() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");

        assertThat(get(entrar(u), "/api/ponto/pendencias").getContentAsString()).isEqualTo("[]");
    }

    @Test
    @DisplayName("hoje não conta: o expediente pode estar em andamento")
    void hojeNaoConta() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 0, "00:01");

        assertThat(get(entrar(u), "/api/ponto/pendencias").getContentAsString()).isEqualTo("[]");
    }

    @Test
    @DisplayName("só avisa dos últimos 30 dias")
    void janelaDeTrintaDias() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 31, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 29, "08:00");

        String corpo = get(entrar(u), "/api/ponto/pendencias").getContentAsString();

        assertThat(corpo).contains(LocalDate.now(ZONA).minusDays(29).toString());
        assertThat(corpo).doesNotContain(LocalDate.now(ZONA).minusDays(31).toString());
    }

    @Test
    @DisplayName("a pendência de ontem nunca impede de marcar hoje")
    void naoBloqueiaAMarcacaoDeHoje() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        String token = entrar(u);

        int status = baterPonto(token, "ENTRADA").andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(200);
    }

    @Test
    @DisplayName("cada funcionário só vê as próprias pendências")
    void soAsProprias() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario comPendencia = criarUsuario(Perfil.FUNCIONARIO, est);
        Usuario semPendencia = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(comPendencia.getFuncionario(), est, "ENTRADA", 1, "08:00");

        assertThat(get(entrar(semPendencia), "/api/ponto/pendencias").getContentAsString())
                .isEqualTo("[]");
    }

    @Test
    @DisplayName("o RH e o admin consultam a pendência de outro; funcionário e auditor recebem 403")
    void consultaPorMatricula() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 1, "08:00");
        String caminho = "/api/ponto/pendencias/" + alvo.getFuncionario().getMatricula();

        assertThat(get(entrar(criarUsuario(Perfil.RH, est)), caminho).getContentAsString())
                .contains("ENTRADA_SEM_SAIDA");
        assertThat(get(entrar(criarUsuario(Perfil.ADMIN, est)), caminho).getStatus())
                .isEqualTo(200);
        assertThat(get(entrar(criarUsuario(Perfil.FUNCIONARIO, est)), caminho).getStatus())
                .isEqualTo(403);
        assertThat(get(entrar(criarUsuario(Perfil.AUDITOR, est)), caminho).getStatus())
                .isEqualTo(403);
    }

    @Test
    @DisplayName("o resumo lista a pendência e o total de horas continua igual ao de antes (0 h)")
    void resumoSinalizaENaoMudaOTotal() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        LocalDate hoje = LocalDate.now(ZONA);

        String corpo =
                get(
                                entrar(u),
                                "/api/ponto/resumo?filtro=custom&dataInicio=%s&dataFim=%s"
                                        .formatted(hoje.minusDays(3), hoje))
                        .getContentAsString();

        assertThat(corpo).contains("\"totalHoras\":0.0").contains("ENTRADA_SEM_SAIDA");
    }

    @Test
    @DisplayName("marcação depois das 23:30 é aceita e vem sinalizada; até as 23:30 não")
    void sinalizaDepoisDasVinteETresETrinta() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "23:45");
        String token = entrar(u);

        consultar(token, "/api/ponto/registros")
                .andExpect(jsonPath("$[?(@.hora=='23:45')].aposLimiteDoDia").value(true))
                .andExpect(jsonPath("$[?(@.hora=='08:00')].aposLimiteDoDia").value(false));
    }
}
