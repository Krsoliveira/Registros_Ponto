package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** API do padrão de jornada em ciclo (#149, CA-05 a CA-09). */
class PadraoDeJornadaApiTest extends IntegracaoBase {

    private static final LocalDate HOJE = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

    private static final String SABADO_DE_4H = padrao("480,480,480,480,480,240,0", "true");

    @Autowired private DataSource fonte;

    private static String padrao(String minutos, String abate) {
        return "{\"minutosPorDia\":[%s],\"referencia\":\"2026-11-02\",\"feriadoAbate\":%s}"
                .formatted(minutos, abate);
    }

    @Test
    @DisplayName("CA-07: definir o padrão grava a média como carga e a resposta traz os dois")
    void defineEResponde() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions resposta =
                atualizar(token, alvo, "{\"padraoDeJornada\":" + padrao("660,0", "false") + "}");

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(corpo(resposta))
                .contains("\"cargaHorariaSemanal\":38.5,")
                .contains("\"minutosPorDia\":[660,0]")
                .contains("\"feriadoAbate\":false");
        assertThat(cargaDoCadastro(alvo)).isEqualTo("38.50");
    }

    @Test
    @DisplayName("o cadastro com padrão vale desde sempre, com a média como carga")
    void cadastroComPadrao() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        String matricula = "PAD" + System.nanoTime() % 1_000_000_000L;
        String corpo =
                ("{\"matricula\":\"%s\",\"nome\":\"Pessoa Teste\",\"senha\":\"Senha-nova-1\","
                                + "\"cpf\":\"%s\",\"padraoDeJornada\":%s}")
                        .formatted(matricula, CpfsDeTeste.proximo(), SABADO_DE_4H);

        ResultActions resposta = enviar(token, "/api/funcionarios", corpo);

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(corpo(resposta))
                .contains("\"cargaHorariaSemanal\":44,")
                .contains("\"padraoDeJornada\"");
    }

    @Test
    @DisplayName("CA-05: padrão agendado aparece como próximo; data passada dá 400 sem mudar nada")
    void agendadoEPassado() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        int antes = vigencias(alvo);

        ResultActions passado = atualizar(token, alvo, comData(SABADO_DE_4H, HOJE.minusDays(1)));

        assertThat(status(passado)).isEqualTo(400);
        assertThat(vigencias(alvo)).isEqualTo(antes);

        ResultActions futuro = atualizar(token, alvo, comData(SABADO_DE_4H, HOJE.plusDays(3)));

        assertThat(corpo(futuro))
                .contains("\"cargaHorariaSemanal\":40,")
                .contains("\"proximoPadraoDeJornada\"")
                .doesNotContain("\"padraoDeJornada\"");
    }

    @Test
    @DisplayName("CA-06: padrão inválido dá 400 e nada é gravado, nem o nome enviado junto")
    void invalido() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        int antes = vigencias(alvo);
        String referencia = "\"referencia\":\"2026-11-02\",\"feriadoAbate\":true";

        for (String invalido :
                new String[] {
                    padrao("480", "true"),
                    padrao("480,-1", "true"),
                    padrao("480,1441", "true"),
                    padrao("0,0", "true"),
                    padrao("480,null", "true"),
                    padrao("480.5,0", "true"),
                    padrao("480,\"x\"", "true"),
                    padrao("480,0", "null"),
                    "{\"minutosPorDia\":[480,0],\"feriadoAbate\":true}",
                    "{" + referencia + "}",
                    // média acima de 60 h e abaixo de 1 h por semana
                    padrao("720,720", "true"),
                    padrao("1,0", "true")
                }) {
            ResultActions resposta =
                    atualizar(
                            token,
                            alvo,
                            "{\"nome\":\"Outro Nome\",\"padraoDeJornada\":" + invalido + "}");

            assertThat(status(resposta)).as(invalido).isEqualTo(400);
        }
        assertThat(vigencias(alvo)).isEqualTo(antes);
        assertThat(funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow().getNome())
                .doesNotContain("Outro Nome");
    }

    @Test
    @DisplayName("carga que não bate com o padrão dá 400; a que bate é aceita")
    void cargaJuntoDoPadrao() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String corpo = "{\"cargaHorariaSemanal\":%s,\"padraoDeJornada\":" + SABADO_DE_4H + "}";

        assertThat(status(atualizar(token, alvo, corpo.formatted("40")))).isEqualTo(400);
        assertThat(status(atualizar(token, alvo, corpo.formatted("44")))).isEqualTo(200);
    }

    @Test
    @DisplayName("CA-08: só a carga não apaga o padrão; removendo junto, passa")
    void removerPadrao() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        atualizar(token, alvo, "{\"padraoDeJornada\":" + SABADO_DE_4H + "}");

        ResultActions soCarga = atualizar(token, alvo, "{\"cargaHorariaSemanal\":40}");
        ResultActions mesmaCarga = atualizar(token, alvo, "{\"cargaHorariaSemanal\":44}");

        assertThat(status(soCarga)).isEqualTo(400);
        assertThat(corpo(mesmaCarga)).contains("\"padraoDeJornada\"");
        assertThat(status(atualizar(token, alvo, "{\"removerPadraoDeJornada\":true}")))
                .isEqualTo(400);

        ResultActions removido =
                atualizar(
                        token,
                        alvo,
                        "{\"removerPadraoDeJornada\":true,\"cargaHorariaSemanal\":44}");

        assertThat(status(removido)).isEqualTo(200);
        assertThat(corpo(removido))
                .contains("\"cargaHorariaSemanal\":44,")
                .doesNotContain("\"padraoDeJornada\"");
    }

    @Test
    @DisplayName("CA-09: funcionário e auditor não definem padrão; sem login, negado")
    void soQuemGerencia() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String corpo = "{\"padraoDeJornada\":" + SABADO_DE_4H + "}";
        int antes = vigencias(alvo);

        for (Perfil perfil : new Perfil[] {Perfil.FUNCIONARIO, Perfil.AUDITOR}) {
            assertThat(status(atualizar(entrar(criarUsuario(perfil)), alvo, corpo)))
                    .as(perfil.name())
                    .isEqualTo(403);
        }
        exigirNegado(atualizar(null, alvo, corpo));
        assertThat(vigencias(alvo)).isEqualTo(antes);
    }

    // ── apoio ───────────────────────────────────────────────────

    private static String comData(String padrao, LocalDate desde) {
        return "{\"padraoDeJornada\":%s,\"cargaVigenteDesde\":\"%s\"}".formatted(padrao, desde);
    }

    private ResultActions atualizar(String token, Usuario alvo, String corpo) throws Exception {
        return substituir(token, "/api/funcionarios/" + alvo.getFuncionario().getId(), corpo);
    }

    private static int status(ResultActions resposta) {
        return resposta.andReturn().getResponse().getStatus();
    }

    private static String corpo(ResultActions resposta) throws Exception {
        return resposta.andReturn().getResponse().getContentAsString();
    }

    private int vigencias(Usuario alvo) {
        return new JdbcTemplate(fonte)
                .queryForObject(
                        "SELECT count(*) FROM jornada_funcionario WHERE funcionario_id = ?",
                        Integer.class,
                        alvo.getFuncionario().getId());
    }

    private String cargaDoCadastro(Usuario alvo) {
        return new JdbcTemplate(fonte)
                .queryForObject(
                        "SELECT carga_horaria_semanal::text FROM funcionarios WHERE id = ?",
                        String.class,
                        alvo.getFuncionario().getId());
    }
}
