package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** #147: a carga horária semanal muda com vigência, e o passado não é recalculado. */
class JornadaComVigenciaApiTest extends IntegracaoBase {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Pattern TOTAL_ESPERADO =
            Pattern.compile("\"totalEsperado\"\\s*:\\s*([0-9.]+)");
    private static final int CARGA_DO_TESTE = 40;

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

    private static String novaCarga(int carga, LocalDate desde) {
        String data = desde == null ? "" : ",\"cargaVigenteDesde\":\"" + desde + "\"";
        return "{\"cargaHorariaSemanal\":" + carga + data + "}";
    }

    private ResultActions trocarCarga(String token, Usuario alvo, int carga, LocalDate desde)
            throws Exception {
        return substituir(
                token,
                "/api/funcionarios/" + alvo.getFuncionario().getId(),
                novaCarga(carga, desde));
    }

    private double totalEsperado(String token) throws Exception {
        Matcher m = TOTAL_ESPERADO.matcher(texto(consultar(token, "/api/banco-horas")));
        assertThat(m.find()).isTrue();
        return Double.parseDouble(m.group(1));
    }

    private List<Map<String, Object>> vigenciasNoBanco(Usuario alvo) {
        return new JdbcTemplate(fonte)
                .queryForList(
                        "SELECT carga_horaria_semanal, vigente_desde, registrado_por"
                                + " FROM jornada_funcionario WHERE funcionario_id = ?"
                                + " ORDER BY vigente_desde",
                        alvo.getFuncionario().getId());
    }

    /** Funcionário com uma marcação de dez dias atrás, para o banco de horas ter passado. */
    private Usuario funcionarioComPassado() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        semearMarcacaoEm(u.getFuncionario(), estabelecimentoPadrao(), "ENTRADA", 10, "08:00");
        return u;
    }

    @Test
    @DisplayName(
            "carga agendada para o futuro: hoje continua a atual e a próxima aparece na resposta")
    void cargaFutura() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String token = entrar(admin);
        Usuario alvo = funcionarioComPassado();
        String tokenDoAlvo = entrar(alvo);
        double antes = totalEsperado(tokenDoAlvo);
        LocalDate daquiAUmaSemana = hoje().plusDays(7);

        ResultActions resposta = trocarCarga(token, alvo, 20, daquiAUmaSemana);

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(texto(resposta))
                .contains("\"cargaHorariaSemanal\":" + CARGA_DO_TESTE)
                .contains("\"proximaCargaHorariaSemanal\":20")
                .contains("\"proximaCargaVigenteDesde\":\"" + daquiAUmaSemana + "\"");
        assertThat(totalEsperado(tokenDoAlvo)).isEqualTo(antes);
        assertThat(vigenciasNoBanco(alvo))
                .last()
                .satisfies(v -> {
                    assertThat((BigDecimal) v.get("carga_horaria_semanal"))
                            .isEqualByComparingTo("20");
                    assertThat(v.get("registrado_por")).isEqualTo(admin.getLogin());
                });
    }

    @Test
    @DisplayName("trocar a carga hoje não recalcula o passado: só o dia de hoje muda")
    void trocaHojeNaoMexeNoPassado() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        Usuario alvo = funcionarioComPassado();
        String tokenDoAlvo = entrar(alvo);
        double antes = totalEsperado(tokenDoAlvo);

        assertThat(status(trocarCarga(token, alvo, 20, null))).isEqualTo(200);

        // Hoje sai de 8 h (40/5) para 4 h (20/5), se hoje for dia útil; os dez dias anteriores
        // continuam com a carga de antes.
        DayOfWeek dia = hoje().getDayOfWeek();
        boolean hojeEhFeriado =
                CalendarioNacional.doAno(hoje().getYear()).stream()
                        .anyMatch(d ->
                                d.data().equals(hoje())
                                        && d.tipo() == CalendarioNacional.Tipo.FERIADO);
        boolean hojeEhUtil = dia != DayOfWeek.SATURDAY && dia != DayOfWeek.SUNDAY && !hojeEhFeriado;
        double diferencaDeHoje = hojeEhUtil ? 4.0 : 0.0;
        assertThat(totalEsperado(tokenDoAlvo)).isEqualTo(antes - diferencaDeHoje);
        assertThat(texto(consultar(token, "/api/funcionarios/" + alvo.getFuncionario().getId())))
                .contains("\"cargaHorariaSemanal\":20")
                .doesNotContain("proximaCarga");
    }

    @Test
    @DisplayName("data no passado é recusada com 400 e nada muda")
    void dataPassadaRecusada() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions resposta = trocarCarga(token, alvo, 20, hoje().minusDays(1));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(vigenciasNoBanco(alvo)).isEmpty();
        assertThat(funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow())
                .extracting("cargaHorariaSemanal", as(InstanceOfAssertFactories.BIG_DECIMAL))
                .isEqualByComparingTo(BigDecimal.valueOf(CARGA_DO_TESTE));
    }

    @Test
    @DisplayName("data inválida não altera nenhum outro campo do cadastro")
    void recusaAntesDeAlterar() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String nomeAntes = alvo.getFuncionario().getNome();

        ResultActions resposta =
                substituir(
                        token,
                        "/api/funcionarios/" + alvo.getFuncionario().getId(),
                        "{\"nome\":\"Outro Nome\",\"cargaHorariaSemanal\":20,"
                                + "\"cargaVigenteDesde\":\""
                                + hoje().minusDays(3)
                                + "\"}");

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow().getNome())
                .isEqualTo(nomeAntes);
    }

    @Test
    @DisplayName(
            "cadastro grava a carga inicial vigente desde sempre e recusa carga fora de 1 a 60")
    void cadastro() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        String cpf = CpfsDeTeste.proximo();
        String corpo =
                "{\"matricula\":\"JV%d\",\"nome\":\"Nova Pessoa\",\"turno\":\"Comercial\","
                        + "\"cargaHorariaSemanal\":%d,\"senha\":\"Senha-nova-1\",\"cpf\":\"%s\"}";
        long sufixo = System.nanoTime();

        assertThat(status(enviar(token, "/api/funcionarios", corpo.formatted(sufixo, 0, cpf))))
                .isEqualTo(400);
        assertThat(status(enviar(token, "/api/funcionarios", corpo.formatted(sufixo, 61, cpf))))
                .isEqualTo(400);
        assertThat(status(enviar(token, "/api/funcionarios", corpo.formatted(sufixo, 30, cpf))))
                .isEqualTo(200);

        Long id = funcionarios.findByMatricula("JV" + sufixo).orElseThrow().getId();
        List<Map<String, Object>> vigencias =
                new JdbcTemplate(fonte)
                        .queryForList(
                                "SELECT carga_horaria_semanal, vigente_desde"
                                        + " FROM jornada_funcionario WHERE funcionario_id = ?",
                                id);
        assertThat(vigencias).hasSize(1);
        assertThat((BigDecimal) vigencias.get(0).get("carga_horaria_semanal"))
                .isEqualByComparingTo("30");
        assertThat(vigencias.get(0).get("vigente_desde").toString()).isEqualTo("1900-01-01");
    }
}
