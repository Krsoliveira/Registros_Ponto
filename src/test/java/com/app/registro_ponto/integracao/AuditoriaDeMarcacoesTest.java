package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** #79b: o auditor consulta marcações e localização, e cada consulta deixa rastro (fail-closed). */
class AuditoriaDeMarcacoesTest extends IntegracaoBase {

    private static final String COM_LOCALIZACAO =
            "{\"tipoMarcacao\":\"ENTRADA\",\"nomeLocal\":\"Matriz\","
                    + "\"latitude\":-23.55052,\"longitude\":-46.63331}";
    private static final String SEM_LOCALIZACAO =
            "{\"tipoMarcacao\":\"ENTRADA\",\"nomeLocal\":\"Home\"}";

    @Autowired private DataSource dataSource;
    @Autowired private ConexaoDoDono dono;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private Usuario funcionarioQueMarcou(String corpo) throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        assertThat(status(enviar(entrar(u), "/api/ponto/bater", corpo))).isEqualTo(200);
        return u;
    }

    private static String periodoDeHoje() {
        LocalDate hoje = LocalDate.now();
        return "inicio=%s&fim=%s".formatted(hoje.minusDays(1), hoje.plusDays(1));
    }

    private static String consultaDe(Usuario alvo) {
        return "/api/auditoria/marcacoes?matricula=%s&%s"
                .formatted(alvo.getLogin(), periodoDeHoje());
    }

    private List<Map<String, Object>> eventosSobre(Usuario alvo) {
        return jdbc().queryForList(
                        "SELECT * FROM evento_arp WHERE funcionario_id = ? ORDER BY id",
                        alvo.getFuncionario().getId());
    }

    // ── o que o auditor vê ──────────────────────────────────────

    @Test
    @DisplayName("o auditor vê as marcações do funcionário com a coordenada, o NSR e o hash")
    void auditorVeACoordenada() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        ResultActions r = consultar(auditor, consultaDe(alvo));

        assertThat(status(r)).isEqualTo(200);
        assertThat(texto(r))
                .contains("\"latitude\":-23.55052")
                .contains("\"longitude\":-46.63331")
                .contains("\"nsr\":1")
                .contains("\"origem\":\"NOVA\"")
                .containsPattern("\"hash\":\"[0-9a-f]{64}\"")
                .contains("\"total\":1");
    }

    @Test
    @DisplayName("quem não é auditor recebe 403 em toda a área de auditoria")
    void soAuditorEntra() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);

        for (Perfil perfil : new Perfil[] {Perfil.ADMIN, Perfil.RH, Perfil.FUNCIONARIO}) {
            String token = entrar(criarUsuario(perfil));
            assertThat(status(consultar(token, consultaDe(alvo)))).as("%s", perfil).isEqualTo(403);
            assertThat(status(consultar(token, "/api/auditoria/funcionarios")))
                    .as("%s", perfil)
                    .isEqualTo(403);
        }
        exigirNegado(consultar(null, consultaDe(alvo)));
        assertThat(eventosSobre(alvo)).isEmpty();
    }

    @Test
    @DisplayName("a lista de funcionários do auditor traz o CPF mascarado e é paginada com teto")
    void listaMascaradaEPaginada() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        String pagina = texto(consultar(auditor, "/api/auditoria/funcionarios?tamanho=1"));
        String enorme = texto(consultar(auditor, "/api/auditoria/funcionarios?tamanho=100000"));
        String busca =
                texto(consultar(auditor, "/api/auditoria/funcionarios?busca=" + u.getLogin()));

        assertThat(pagina).contains("\"tamanho\":1").contains("\"itens\":[{");
        assertThat(enorme).contains("\"tamanho\":200");
        assertThat(busca).contains(u.getLogin()).contains("***");
        assertThat(busca).doesNotContain(u.getFuncionario().getCpf());
    }

    @Test
    @DisplayName("a busca trata % e _ como texto, não como curinga")
    void buscaEscapaCuringas() throws Exception {
        criarUsuario(Perfil.FUNCIONARIO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        assertThat(texto(consultar(auditor, "/api/auditoria/funcionarios?busca=%25")))
                .contains("\"total\":0");
        assertThat(texto(consultar(auditor, "/api/auditoria/funcionarios?busca=_")))
                .contains("\"total\":0");
    }

    @Test
    @DisplayName("o auditor confere a cadeia de um estabelecimento (somente leitura)")
    void auditorConfereACadeia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String caminho = "/api/estabelecimentos/" + est.getId() + "/verificacao-da-cadeia";

        assertThat(status(consultar(entrar(criarUsuario(Perfil.AUDITOR)), caminho))).isEqualTo(200);
        assertThat(status(consultar(entrar(criarUsuario(Perfil.RH)), caminho))).isEqualTo(403);
    }

    // ── o rastro ────────────────────────────────────────────────

    @Test
    @DisplayName("cada consulta grava um evento com quem, de quem e o resumo, sem a coordenada")
    void consultaDeixaRastro() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);
        Usuario quemAudita = criarUsuario(Perfil.AUDITOR);
        String auditor = entrar(quemAudita);

        consultar(auditor, consultaDe(alvo));
        consultar(auditor, consultaDe(alvo));

        List<Map<String, Object>> eventos = eventosSobre(alvo);
        assertThat(eventos).hasSize(2);
        Map<String, Object> evento = eventos.get(0);
        assertThat(evento.get("tipo")).isEqualTo("CONSULTA_LOCALIZACAO");
        assertThat(evento.get("ator_login")).isEqualTo(quemAudita.getLogin());
        assertThat(((Number) evento.get("ator_usuario_id")).longValue())
                .isEqualTo(quemAudita.getId());
        assertThat(evento.get("cpf_afetado")).isEqualTo(alvo.getFuncionario().getCpf());
        String detalhe = (String) evento.get("detalhe");
        assertThat(detalhe)
                .contains("marcacoes=1")
                .contains("com_localizacao=1")
                .contains("periodo=");
        assertThat(detalhe).doesNotContain("-23.55052").doesNotContain("-46.63331");
    }

    @Test
    @DisplayName("marcação sem GPS conta como sem localização no resumo do evento")
    void semGpsNoResumo() throws Exception {
        Usuario alvo = funcionarioQueMarcou(SEM_LOCALIZACAO);

        consultar(entrar(criarUsuario(Perfil.AUDITOR)), consultaDe(alvo));

        assertThat((String) eventosSobre(alvo).get(0).get("detalhe"))
                .contains("marcacoes=1")
                .contains("com_localizacao=0");
    }

    @Test
    @DisplayName(
            "consulta sem resultado também deixa rastro (a tentativa de ver é o que se audita)")
    void consultaVaziaTambemDeixaRastro() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions r =
                consultar(
                        entrar(criarUsuario(Perfil.AUDITOR)),
                        "/api/auditoria/marcacoes?matricula=%s&inicio=2020-01-01&fim=2020-01-31"
                                .formatted(alvo.getLogin()));

        assertThat(status(r)).isEqualTo(200);
        assertThat(eventosSobre(alvo)).hasSize(1);
        assertThat((String) eventosSobre(alvo).get(0).get("detalhe")).contains("marcacoes=0");
    }

    @Test
    @DisplayName("sem conseguir gravar o rastro, a consulta falha e a coordenada não sai")
    void semRastroSemDado() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));
        dono.jdbc().execute("REVOKE INSERT ON evento_arp FROM registro_ponto_app");
        try {
            ResultActions r = consultar(auditor, consultaDe(alvo));

            assertThat(status(r)).isEqualTo(500);
            assertThat(texto(r)).doesNotContain("-23.55052").doesNotContain("latitude");
        } finally {
            dono.jdbc().execute("GRANT INSERT ON evento_arp TO registro_ponto_app");
        }
        assertThat(eventosSobre(alvo)).isEmpty();
        // restabelecido o rastro, a consulta volta a funcionar
        assertThat(status(consultar(auditor, consultaDe(alvo)))).isEqualTo(200);
    }

    @Test
    @DisplayName("quem consulta não consegue apagar nem alterar o rastro")
    void rastroImutavel() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);
        consultar(entrar(criarUsuario(Perfil.AUDITOR)), consultaDe(alvo));

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        jdbc().update(
                                        "DELETE FROM evento_arp WHERE funcionario_id = ?",
                                        alvo.getFuncionario().getId()))
                .rootCause()
                .hasMessageContaining("permission denied");
        assertThat(eventosSobre(alvo)).hasSize(1);
    }

    // ── validação ───────────────────────────────────────────────

    @Test
    @DisplayName(
            "matrícula e datas são obrigatórias, e período invertido ou longo demais é recusado")
    void validacoes() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));
        String base = "/api/auditoria/marcacoes?";

        assertThat(status(consultar(auditor, base + periodoDeHoje()))).isEqualTo(400);
        assertThat(status(consultar(auditor, base + "matricula=" + alvo.getLogin())))
                .isEqualTo(400);
        assertThat(
                        status(
                                consultar(
                                        auditor,
                                        base
                                                + "matricula=%s&inicio=ontem&fim=hoje"
                                                        .formatted(alvo.getLogin()))))
                .isEqualTo(400);
        assertThat(
                        status(
                                consultar(
                                        auditor,
                                        base
                                                + "matricula=%s&inicio=2026-02-01&fim=2026-01-01"
                                                        .formatted(alvo.getLogin()))))
                .isEqualTo(400);
        assertThat(
                        status(
                                consultar(
                                        auditor,
                                        base
                                                + "matricula=%s&inicio=2020-01-01&fim=2026-01-01"
                                                        .formatted(alvo.getLogin()))))
                .isEqualTo(400);
        assertThat(status(consultar(auditor, base + "matricula=NAO-EXISTE&" + periodoDeHoje())))
                .isEqualTo(400);
        // nenhuma dessas tentativas devolveu dado, então nenhuma gerou evento
        assertThat(eventosSobre(alvo)).isEmpty();
    }

    @Test
    @DisplayName("o tamanho da página tem teto e a página fora do intervalo vem vazia")
    void paginacaoDasMarcacoes() throws Exception {
        Usuario alvo = funcionarioQueMarcou(COM_LOCALIZACAO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        String enorme = texto(consultar(auditor, consultaDe(alvo) + "&tamanho=999999"));
        String alem = texto(consultar(auditor, consultaDe(alvo) + "&pagina=50"));

        assertThat(enorme).contains("\"tamanho\":200");
        assertThat(alem).contains("\"itens\":[]").doesNotContain("-23.55052");
    }
}
