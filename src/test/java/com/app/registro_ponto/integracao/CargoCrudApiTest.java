package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Cargo é só o tipo, no máximo um por tipo; só o administrador cria, troca, ativa, desativa e
 * exclui. O banco de teste é compartilhado: cada teste devolve os quatro tipos ao estado de
 * partida.
 */
class CargoCrudApiTest extends IntegracaoBase {

    @Autowired private DataSource fonte;

    private JdbcTemplate banco() {
        return new JdbcTemplate(fonte);
    }

    @AfterEach
    void restaurarOsQuatroTipos() {
        for (String[] tipo :
                new String[][] {
                    {"GERENCIA", "Gerência"},
                    {"LIDERANCA", "Liderança"},
                    {"ADMINISTRATIVO", "Administrativo"},
                    {"OPERACIONAL", "Operacional"}
                }) {
            banco().update("UPDATE cargos SET ativo = true WHERE grupo = ?", tipo[0]);
            banco().update(
                            "INSERT INTO cargos (grupo, titulo) SELECT ?, ? WHERE NOT EXISTS"
                                    + " (SELECT 1 FROM cargos WHERE grupo = ?)",
                            tipo[0],
                            tipo[1],
                            tipo[0]);
        }
    }

    private MockHttpServletResponse get(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private MockHttpServletResponse enviarJson(String token, String caminho, String json)
            throws Exception {
        return enviar(token, caminho, json).andReturn().getResponse();
    }

    private MockHttpServletResponse excluirCargo(String token, long id) throws Exception {
        return mvc.perform(
                        MockMvcRequestBuilders.delete("/api/cargos/" + id)
                                .header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse();
    }

    private long idDoTipo(String grupo) {
        return banco().queryForObject("SELECT id FROM cargos WHERE grupo = ?", Long.class, grupo);
    }

    private void tirarOTipo(String grupo) {
        banco().update(
                        "UPDATE funcionarios SET cargo_id = NULL WHERE cargo_id = ?",
                        idDoTipo(grupo));
        banco().update("DELETE FROM cargos WHERE grupo = ?", grupo);
    }

    @Test
    @DisplayName("a lista traz os quatro tipos, o título é o nome do tipo e a página tem o total")
    void listaDosTipos() throws Exception {
        MockHttpServletResponse r = get(entrar(criarUsuario(Perfil.ADMIN)), "/api/cargos");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains("\"titulo\":\"Gerência\"")
                .contains("\"grupo\":\"GERENCIA\"")
                .contains("\"grupoNome\":\"Gerência\"")
                .contains("\"ativo\":true")
                .contains("\"funcionarios\":");
        assertThat(Long.parseLong(r.getHeader("X-Total-Count"))).isGreaterThanOrEqualTo(4);
    }

    @Test
    @DisplayName("cadastrar um tipo que não existe cria o cargo; o título enviado é ignorado")
    void cadastrar() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        tirarOTipo("LIDERANCA");

        MockHttpServletResponse r =
                enviarJson(
                        admin,
                        "/api/cargos",
                        "{\"titulo\":\"Qualquer coisa\",\"grupo\":\"LIDERANCA\"}");

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains("\"titulo\":\"Liderança\"")
                .contains("\"grupo\":\"LIDERANCA\"")
                .contains("\"funcionarios\":0");
    }

    @Test
    @DisplayName("um segundo cargo do mesmo tipo é recusado com 409")
    void tipoRepetido() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        MockHttpServletResponse r = enviarJson(admin, "/api/cargos", "{\"grupo\":\"OPERACIONAL\"}");

        assertThat(r.getStatus()).isEqualTo(409);
        assertThat(r.getContentAsString()).contains("Já existe um cargo do tipo Operacional");
    }

    @Test
    @DisplayName("tipo inventado ou ausente é recusado com 400")
    void tipoInvalido() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(enviarJson(admin, "/api/cargos", "{\"grupo\":\"CHEFE\"}").getStatus())
                .isEqualTo(400);
        assertThat(enviarJson(admin, "/api/cargos", "{\"titulo\":\"x\"}").getStatus())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("trocar o tipo de um cargo troca também o título e leva os funcionários")
    void trocarOTipo() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        tirarOTipo("GERENCIA");
        Usuario pessoa = criarUsuario(Perfil.FUNCIONARIO);
        long operacional = idDoTipo("OPERACIONAL");
        banco().update(
                        "UPDATE funcionarios SET cargo_id = ? WHERE id = ?",
                        operacional,
                        pessoa.getFuncionario().getId());
        tirarOTipo("OPERACIONAL"); // solta o vínculo para o teste montar o seu
        long cargoNovo =
                banco().queryForObject(
                                "INSERT INTO cargos (grupo, titulo) VALUES ('OPERACIONAL', 'Operacional') RETURNING id",
                                Long.class);
        banco().update(
                        "UPDATE funcionarios SET cargo_id = ? WHERE id = ?",
                        cargoNovo,
                        pessoa.getFuncionario().getId());

        MockHttpServletResponse r =
                substituir(admin, "/api/cargos/" + cargoNovo, "{\"grupo\":\"GERENCIA\"}")
                        .andReturn()
                        .getResponse();

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains("\"titulo\":\"Gerência\"")
                .contains("\"grupo\":\"GERENCIA\"")
                .contains("\"funcionarios\":1");
        assertThat(
                        banco().queryForObject(
                                        "SELECT cargo_id FROM funcionarios WHERE id = ?",
                                        Long.class,
                                        pessoa.getFuncionario().getId()))
                .isEqualTo(cargoNovo);
    }

    @Test
    @DisplayName("trocar para um tipo que já existe é recusado com 409")
    void trocarParaTipoExistente() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        MockHttpServletResponse r =
                substituir(
                                admin,
                                "/api/cargos/" + idDoTipo("OPERACIONAL"),
                                "{\"grupo\":\"GERENCIA\"}")
                        .andReturn()
                        .getResponse();

        assertThat(r.getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("desativar e ativar mudam o cargo; desativado some de somenteAtivos")
    void ativarEDesativar() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        long id = idDoTipo("ADMINISTRATIVO");

        MockHttpServletResponse off =
                alterar(admin, "/api/cargos/" + id + "/desativar").andReturn().getResponse();
        String soAtivos = get(admin, "/api/cargos?somenteAtivos=true").getContentAsString();
        MockHttpServletResponse todos = get(admin, "/api/cargos");
        MockHttpServletResponse on =
                alterar(admin, "/api/cargos/" + id + "/ativar").andReturn().getResponse();

        assertThat(off.getStatus()).isEqualTo(200);
        assertThat(off.getContentAsString()).contains("\"ativo\":false");
        assertThat(soAtivos).doesNotContain("\"grupo\":\"ADMINISTRATIVO\"");
        assertThat(todos.getContentAsString()).contains("\"grupo\":\"ADMINISTRATIVO\"");
        assertThat(on.getContentAsString()).contains("\"ativo\":true");
    }

    @Test
    @DisplayName("excluir um cargo sem funcionário funciona; com funcionário vinculado dá 409")
    void excluir() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        long semUso = idDoTipo("LIDERANCA");
        banco().update("UPDATE funcionarios SET cargo_id = NULL WHERE cargo_id = ?", semUso);
        Usuario pessoa = criarUsuario(Perfil.FUNCIONARIO);
        long emUso = idDoTipo("ADMINISTRATIVO");
        banco().update(
                        "UPDATE funcionarios SET cargo_id = ? WHERE id = ?",
                        emUso,
                        pessoa.getFuncionario().getId());

        MockHttpServletResponse recusada = excluirCargo(admin, emUso);
        MockHttpServletResponse feita = excluirCargo(admin, semUso);

        assertThat(recusada.getStatus()).isEqualTo(409);
        assertThat(recusada.getContentAsString()).contains("1 funcionário(s)").contains("desative");
        assertThat(feita.getStatus()).isEqualTo(204);
        assertThat(
                        banco().queryForObject(
                                        "SELECT count(*) FROM cargos WHERE id = ?",
                                        Long.class,
                                        semUso))
                .isZero();
        assertThat(
                        banco().queryForObject(
                                        "SELECT count(*) FROM cargos WHERE id = ?",
                                        Long.class,
                                        emUso))
                .isEqualTo(1);
        banco().update(
                        "UPDATE funcionarios SET cargo_id = NULL WHERE id = ?",
                        pessoa.getFuncionario().getId());
    }

    @Test
    @DisplayName("cargo inexistente: 400 com a mensagem")
    void inexistente() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(excluirCargo(admin, 999999999L).getStatus()).isEqualTo(400);
        assertThat(get(admin, "/api/cargos/999999999").getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName(
            "RH lê a lista, mas não cria, troca, ativa, desativa nem exclui; funcionário e auditor nem leem")
    void permissoes() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        long id = idDoTipo("OPERACIONAL");

        assertThat(get(rh, "/api/cargos").getStatus()).isEqualTo(200);
        assertThat(enviarJson(rh, "/api/cargos", "{\"grupo\":\"OPERACIONAL\"}").getStatus())
                .isEqualTo(403);
        assertThat(
                        substituir(rh, "/api/cargos/" + id, "{\"grupo\":\"OPERACIONAL\"}")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(403);
        assertThat(
                        alterar(rh, "/api/cargos/" + id + "/desativar")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(403);
        assertThat(
                        alterar(rh, "/api/cargos/" + id + "/ativar")
                                .andReturn()
                                .getResponse()
                                .getStatus())
                .isEqualTo(403);
        assertThat(excluirCargo(rh, id).getStatus()).isEqualTo(403);
        assertThat(get(entrar(criarUsuario(Perfil.FUNCIONARIO)), "/api/cargos").getStatus())
                .isEqualTo(403);
        assertThat(get(entrar(criarUsuario(Perfil.AUDITOR)), "/api/cargos").getStatus())
                .isEqualTo(403);
        assertThat(ativo(id)).isTrue();
    }

    @Test
    @DisplayName("cargo desativado não é escolhido para outra pessoa, mas quem já o tem continua")
    void cargoDesativadoNaoEEscolhido() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        long id = idDoTipo("OPERACIONAL");
        alterar(admin, "/api/cargos/" + id + "/desativar");
        Usuario pessoa = criarUsuario(Perfil.FUNCIONARIO);

        MockHttpServletResponse recusada =
                substituir(
                                admin,
                                "/api/funcionarios/" + pessoa.getFuncionario().getId(),
                                "{\"cargoId\":" + id + "}")
                        .andReturn()
                        .getResponse();

        assertThat(recusada.getStatus()).isEqualTo(400);
        assertThat(recusada.getContentAsString()).contains("desativado");
        banco().update(
                        "UPDATE funcionarios SET cargo_id = ? WHERE id = ?",
                        id,
                        pessoa.getFuncionario().getId());
        MockHttpServletResponse mantem =
                substituir(
                                admin,
                                "/api/funcionarios/" + pessoa.getFuncionario().getId(),
                                "{\"cargoId\":" + id + ",\"turno\":\"Noite\"}")
                        .andReturn()
                        .getResponse();
        assertThat(mantem.getStatus()).isEqualTo(200);
        banco().update(
                        "UPDATE funcionarios SET cargo_id = NULL WHERE id = ?",
                        pessoa.getFuncionario().getId());
    }

    private boolean ativo(long id) {
        return banco().queryForObject("SELECT ativo FROM cargos WHERE id = ?", Boolean.class, id);
    }
}
