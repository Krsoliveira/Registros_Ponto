package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** #148: feriados por estabelecimento zeram o esperado; facultativo só avisa. */
class FeriadoApiTest extends IntegracaoBase {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Pattern TOTAL_ESPERADO =
            Pattern.compile("\"totalEsperado\"\\s*:\\s*([0-9.]+)");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d+)");

    /** Carga dos usuários de teste (40 h) dividida pelos cinco dias. */
    private static final double HORAS_DO_DIA = 8.0;

    private static final int DIAS_DE_HISTORICO = 20;

    @Autowired private DataSource fonte;

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static LocalDate hoje() {
        return LocalDate.now(SAO_PAULO);
    }

    /** Um dia útil no passado recente que não é feriado nacional (o teste usa o relógio real). */
    private static LocalDate diaUtilRecente() {
        LocalDate dia = hoje().minusDays(3);
        while (dia.getDayOfWeek() == DayOfWeek.SATURDAY
                || dia.getDayOfWeek() == DayOfWeek.SUNDAY
                || ehFeriadoNacional(dia)) {
            dia = dia.minusDays(1);
        }
        return dia;
    }

    private static boolean ehFeriadoNacional(LocalDate dia) {
        return CalendarioNacional.doAno(dia.getYear()).stream()
                .anyMatch(d -> d.data().equals(dia) && d.tipo() == CalendarioNacional.Tipo.FERIADO);
    }

    private static String feriado(
            Long estabelecimentoId, LocalDate data, String nome, String tipo) {
        return "{\"estabelecimentoId\":%d,\"data\":\"%s\",\"nome\":\"%s\",\"tipo\":\"%s\"}"
                .formatted(estabelecimentoId, data, nome, tipo);
    }

    private double totalEsperado(String token) throws Exception {
        Matcher m = TOTAL_ESPERADO.matcher(texto(consultar(token, "/api/banco-horas")));
        assertThat(m.find()).isTrue();
        return Double.parseDouble(m.group(1));
    }

    private static Long idDe(ResultActions r) throws Exception {
        Matcher m = ID.matcher(texto(r));
        assertThat(m.find()).isTrue();
        return Long.valueOf(m.group(1));
    }

    /**
     * Funcionário do estabelecimento com uma marcação de 20 dias atrás (o esperado tem passado).
     */
    private Usuario funcionarioCom(Estabelecimento est) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        var f = u.getFuncionario();
        // Jornada já começou antes do histórico semeado (V16: dias anteriores ao primeiro dia = 0
        // h).
        f.setPrimeiroDiaDeTrabalho(hoje().minusDays(DIAS_DE_HISTORICO + 5));
        funcionarios.save(f);
        semearMarcacaoEm(f, est, "ENTRADA", DIAS_DE_HISTORICO, "08:00");
        return u;
    }

    private ResultActions remover(String token, Long id) throws Exception {
        return mvc.perform(comToken(delete("/api/feriados/" + id), token));
    }

    @Test
    @DisplayName(
            "feriado do estabelecimento zera o esperado do dia só para quem é dele; remover volta")
    void feriadoZeraOEsperado() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Estabelecimento est = criarEstabelecimento();
        Estabelecimento outro = criarEstabelecimento();
        String doEstabelecimento = entrar(funcionarioCom(est));
        String deOutro = entrar(funcionarioCom(outro));
        double antes = totalEsperado(doEstabelecimento);
        double antesDoOutro = totalEsperado(deOutro);

        ResultActions criado =
                enviar(
                        admin,
                        "/api/feriados",
                        feriado(est.getId(), diaUtilRecente(), "Aniversário da cidade", "FERIADO"));

        assertThat(status(criado)).isEqualTo(200);
        assertThat(totalEsperado(doEstabelecimento)).isEqualTo(antes - HORAS_DO_DIA);
        assertThat(totalEsperado(deOutro)).isEqualTo(antesDoOutro);

        assertThat(status(remover(admin, idDe(criado)))).isEqualTo(204);
        assertThat(totalEsperado(doEstabelecimento)).isEqualTo(antes);
        Long removidos =
                new JdbcTemplate(fonte)
                        .queryForObject(
                                "SELECT count(*) FROM feriado WHERE id = ? AND removido_em IS NOT NULL",
                                Long.class,
                                idDe(criado));
        assertThat(removidos).isEqualTo(1);
    }

    @Test
    @DisplayName("ponto facultativo não muda o esperado e aparece como aviso no relatório")
    void facultativoSoAvisa() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Estabelecimento est = criarEstabelecimento();
        String token = entrar(funcionarioCom(est));
        double antes = totalEsperado(token);
        LocalDate dia = diaUtilRecente();

        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(est.getId(), dia, "Ponte", "FACULTATIVO"))))
                .isEqualTo(200);

        assertThat(totalEsperado(token)).isEqualTo(antes);
        String resumo =
                texto(
                        consultar(
                                token,
                                "/api/ponto/resumo?filtro=custom&dataInicio="
                                        + dia
                                        + "&dataFim="
                                        + dia));
        assertThat(resumo)
                .contains("\"tipo\":\"FACULTATIVO\"")
                .contains("Ponto facultativo: Ponte");
    }

    @Test
    @DisplayName("trabalho em feriado aparece sinalizado no relatório")
    void trabalhoEmFeriado() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        LocalDate dia = diaUtilRecente();
        int diasAtras = (int) java.time.temporal.ChronoUnit.DAYS.between(dia, hoje());
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", diasAtras, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", diasAtras, "12:00");
        enviar(admin, "/api/feriados", feriado(est.getId(), dia, "Padroeira", "FERIADO"));

        String resumo =
                texto(
                        consultar(
                                entrar(u),
                                "/api/ponto/resumo?filtro=custom&dataInicio="
                                        + dia
                                        + "&dataFim="
                                        + dia));

        assertThat(resumo).contains("\"trabalhado\":true").contains("adicional");
    }

    @Test
    @DisplayName("a lista do ano traz os nacionais calculados e os do estabelecimento")
    void listaDoAno() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Estabelecimento est = criarEstabelecimento();
        enviar(
                admin,
                "/api/feriados",
                feriado(
                        est.getId(),
                        LocalDate.of(2026, 1, 25),
                        "Aniversário da cidade",
                        "FERIADO"));

        String lista =
                texto(
                        consultar(
                                admin,
                                "/api/feriados?estabelecimentoId=" + est.getId() + "&ano=2026"));

        assertThat(lista)
                .contains("\"data\":\"2026-11-20\"")
                .contains("\"data\":\"2026-01-25\"")
                .contains("Aniversário da cidade")
                .contains("\"nacional\":true")
                .contains("\"nacional\":false");
    }

    @Test
    @DisplayName(
            "recusa data que já é feriado nacional, repetida, sem nome, tipo inválido e ano absurdo")
    void validacoes() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Long est = criarEstabelecimento().getId();
        LocalDate dia = LocalDate.of(2026, 3, 19);
        assertThat(status(enviar(admin, "/api/feriados", feriado(est, dia, "São José", "FERIADO"))))
                .isEqualTo(200);

        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(
                                                est,
                                                LocalDate.of(2026, 12, 25),
                                                "Natal",
                                                "FERIADO"))))
                .isEqualTo(400);
        assertThat(status(enviar(admin, "/api/feriados", feriado(est, dia, "Outro", "FERIADO"))))
                .isEqualTo(400);
        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(est, dia.plusDays(1), " ", "FERIADO"))))
                .isEqualTo(400);
        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(est, dia.plusDays(1), "X", "FOLGA"))))
                .isEqualTo(400);
        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(est, LocalDate.of(1800, 1, 2), "X", "FERIADO"))))
                .isEqualTo(400);
        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/feriados",
                                        feriado(999_999L, dia.plusDays(1), "X", "FERIADO"))))
                .isEqualTo(400);
        assertThat(
                        status(
                                consultar(
                                        admin,
                                        "/api/feriados?estabelecimentoId=" + est + "&ano=99999")))
                .isEqualTo(400);
    }

    @Test
    @DisplayName("só o administrador consulta, cadastra e remove feriados")
    void soAdministrador() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Long est = criarEstabelecimento().getId();
        Long id =
                idDe(
                        enviar(
                                admin,
                                "/api/feriados",
                                feriado(est, LocalDate.of(2026, 8, 15), "Assunção", "FERIADO")));

        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.FUNCIONARIO, Perfil.AUDITOR}) {
            String token = entrar(criarUsuario(perfil));
            assertThat(
                            status(
                                    consultar(
                                            token,
                                            "/api/feriados?estabelecimentoId="
                                                    + est
                                                    + "&ano=2026")))
                    .as("GET por %s", perfil)
                    .isEqualTo(403);
            assertThat(
                            status(
                                    enviar(
                                            token,
                                            "/api/feriados",
                                            feriado(
                                                    est,
                                                    LocalDate.of(2026, 8, 16),
                                                    "X",
                                                    "FERIADO"))))
                    .as("POST por %s", perfil)
                    .isEqualTo(403);
            assertThat(status(remover(token, id))).as("DELETE por %s", perfil).isEqualTo(403);
        }
        exigirNegado(consultar(null, "/api/feriados?estabelecimentoId=" + est + "&ano=2026"));
    }
}
