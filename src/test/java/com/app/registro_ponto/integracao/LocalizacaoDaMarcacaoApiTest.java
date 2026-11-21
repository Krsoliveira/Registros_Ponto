package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** A coordenada da marcação fica disponível para conferência: ao dono e ao administrador. */
class LocalizacaoDaMarcacaoApiTest extends IntegracaoBase {

    private static final String COM_LOCALIZACAO =
            "{\"tipoMarcacao\":\"ENTRADA\",\"nomeLocal\":\"Matriz\","
                    + "\"latitude\":-23.55052,\"longitude\":-46.63331}";

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private void marcarComLocalizacao(Usuario u) throws Exception {
        int status =
                enviar(entrar(u), "/api/ponto/bater", COM_LOCALIZACAO)
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(status).isEqualTo(200);
    }

    @Test
    @DisplayName("o funcionário vê a coordenada das próprias marcações")
    void funcionarioVeASuaCoordenada() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        marcarComLocalizacao(u);

        String lista = texto(consultar(entrar(u), "/api/ponto/registros"));

        assertThat(lista).contains("\"latitude\":-23.55052").contains("\"longitude\":-46.63331");
    }

    @Test
    @DisplayName("o administrador NÃO vê a coordenada nos últimos registros: ela é da auditoria")
    void adminNaoVeNosUltimosRegistros() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        marcarComLocalizacao(u);

        String painel =
                texto(consultar(entrar(criarUsuario(Perfil.ADMIN)), "/api/dashboard/admin"));

        assertThat(painel).doesNotContain("-23.55052").doesNotContain("-46.63331");
        assertThat(painel).contains("\"localizacaoRestrita\":true");
    }

    @Test
    @DisplayName("o administrador também não vê a coordenada no relatório de outro funcionário")
    void adminNaoVeNoRelatorioDeOutro() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        marcarComLocalizacao(u);
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        String resumo =
                texto(consultar(admin, "/api/ponto/resumo?filtro=month&matricula=" + u.getLogin()));

        assertThat(resumo)
                .contains("Matriz")
                .doesNotContain("-23.55052")
                .doesNotContain("-46.63331");
        assertThat(resumo).contains("\"localizacaoRestrita\":true");
    }

    @Test
    @DisplayName("o funcionário continua vendo a coordenada no próprio relatório")
    void funcionarioVeNoProprioRelatorio() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        marcarComLocalizacao(u);

        String resumo = texto(consultar(entrar(u), "/api/ponto/resumo?filtro=month"));

        assertThat(resumo).contains("-23.55052").contains("\"localizacaoRestrita\":false");
    }

    @Test
    @DisplayName("o administrador, nas próprias marcações, vê a própria coordenada")
    void adminVeAPropria() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        marcarComLocalizacao(admin);

        String resumo =
                texto(
                        consultar(
                                entrar(admin),
                                "/api/ponto/resumo?filtro=month&matricula=" + admin.getLogin()));

        assertThat(resumo).contains("-23.55052");
    }

    @Test
    @DisplayName("outro funcionário não recebe a coordenada de quem marcou")
    void outroFuncionarioNaoVe() throws Exception {
        marcarComLocalizacao(criarUsuario(Perfil.FUNCIONARIO));
        Usuario outro = criarUsuario(Perfil.FUNCIONARIO);

        String lista = texto(consultar(entrar(outro), "/api/ponto/registros"));

        assertThat(lista).doesNotContain("-23.55052");
        assertThat(texto(consultar(entrar(outro), "/api/dashboard/funcionario")))
                .doesNotContain("-23.55052");
    }

    @Test
    @DisplayName("o painel do administrador continua fechado para funcionário e RH")
    void painelDoAdminFechado() throws Exception {
        marcarComLocalizacao(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(
                        consultar(entrar(criarUsuario(Perfil.FUNCIONARIO)), "/api/dashboard/admin")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(403);
        assertThat(
                        consultar(entrar(criarUsuario(Perfil.RH)), "/api/dashboard/admin")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(403);
    }
}
