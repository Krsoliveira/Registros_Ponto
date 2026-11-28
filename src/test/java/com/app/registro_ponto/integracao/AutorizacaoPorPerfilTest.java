package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cada perfil só chega ao que lhe cabe. Nos casos de acesso negado o corpo enviado é sempre válido:
 * o MVC valida o corpo antes do @PreAuthorize, então um corpo inválido daria 400 e esconderia a
 * permissão.
 */
class AutorizacaoPorPerfilTest extends IntegracaoBase {

    private static final String NOVO_FUNCIONARIO =
            "{\"matricula\":\"%s\",\"nome\":\"Novo\",\"turno\":\"Comercial\","
                    + "\"cargaHorariaSemanal\":40,\"senha\":\"Senha-nova-1\",\"cpf\":\"52998224725\"}";

    private static int status(org.springframework.test.web.servlet.ResultActions r)
            throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("funcionário comum não acessa nenhuma rota administrativa")
    void funcionarioComumNegado() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));
        String id = String.valueOf(alvo.getFuncionario().getId());

        assertThat(status(consultar(token, "/api/funcionarios"))).isEqualTo(403);
        assertThat(status(consultar(token, "/api/funcionarios/" + id))).isEqualTo(403);
        assertThat(status(enviar(token, "/api/funcionarios", NOVO_FUNCIONARIO.formatted("NV1"))))
                .isEqualTo(403);
        assertThat(status(substituir(token, "/api/funcionarios/" + id, "{\"nome\":\"Outro\"}")))
                .isEqualTo(403);
        assertThat(status(alterar(token, "/api/funcionarios/" + id + "/desativar"))).isEqualTo(403);
        assertThat(status(alterar(token, "/api/funcionarios/" + id + "/ativar"))).isEqualTo(403);
        assertThat(
                        status(
                                alterar(
                                        token,
                                        "/api/funcionarios/" + id + "/senha",
                                        "{\"novaSenha\":\"Outra-senha-1\"}")))
                .isEqualTo(403);
        assertThat(status(consultar(token, "/api/cargos"))).isEqualTo(403);
        assertThat(status(consultar(token, "/api/permissoes/recursos"))).isEqualTo(403);
        assertThat(
                        status(
                                substituir(
                                        token,
                                        "/api/permissoes/recursos/FUNCIONARIO_CRUD",
                                        "{\"perfis\":[\"ADMIN\",\"FUNCIONARIO\"]}")))
                .isEqualTo(403);
        assertThat(status(consultar(token, "/api/dashboard/admin"))).isEqualTo(403);
    }

    @Test
    @DisplayName("a recusa de funcionário comum não muda dados")
    void recusaNaoAltera() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        alterar(token, "/api/funcionarios/" + alvo.getFuncionario().getId() + "/desativar");

        assertThat(funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow().isAtivo())
                .isTrue();
        assertThat(usuarios.findByLogin(alvo.getLogin()).orElseThrow().isAtivo()).isTrue();
    }

    @Test
    @DisplayName("RH gerencia funcionários, mas não configura permissões nem vê o painel do admin")
    void rhPodeGerenciarFuncionariosApenas() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));

        assertThat(status(consultar(token, "/api/funcionarios"))).isEqualTo(200);
        assertThat(status(consultar(token, "/api/cargos"))).isEqualTo(200);
        assertThat(status(consultar(token, "/api/permissoes/recursos"))).isEqualTo(403);
        assertThat(
                        status(
                                substituir(
                                        token,
                                        "/api/permissoes/recursos/FUNCIONARIO_CRUD",
                                        "{\"perfis\":[\"ADMIN\",\"RH\"]}")))
                .isEqualTo(403);
        assertThat(status(consultar(token, "/api/dashboard/admin"))).isEqualTo(403);
    }

    @Test
    @DisplayName("administrador acessa as rotas administrativas")
    void administradorAcessa() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(status(consultar(token, "/api/funcionarios"))).isEqualTo(200);
        assertThat(status(consultar(token, "/api/permissoes/recursos"))).isEqualTo(200);
        assertThat(status(consultar(token, "/api/dashboard/admin"))).isEqualTo(200);
    }

    @Test
    @DisplayName(
            "quem marca ponto é quem tem funcionário vinculado: RH e admin marcam, o auditor não")
    void marcarPontoDependeDoVinculo() throws Exception {
        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.ADMIN, Perfil.FUNCIONARIO}) {
            String token = entrar(criarUsuario(perfil));

            assertThat(status(baterPonto(token, "ENTRADA"))).as(perfil.name()).isEqualTo(200);
        }

        assertThat(status(baterPonto(entrar(criarUsuario(Perfil.AUDITOR)), "ENTRADA")))
                .isEqualTo(403);
    }

    @Test
    @DisplayName("o administrador retira o acesso do RH e a mudança vale na hora")
    void permissaoRevogadaValeNaHora() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String rh = entrar(criarUsuario(Perfil.RH));
        assertThat(status(consultar(rh, "/api/funcionarios"))).isEqualTo(200);

        try {
            substituir(
                    admin, "/api/permissoes/recursos/FUNCIONARIO_CRUD", "{\"perfis\":[\"ADMIN\"]}");

            assertThat(status(consultar(rh, "/api/funcionarios"))).isEqualTo(403);
        } finally {
            substituir(
                    admin,
                    "/api/permissoes/recursos/FUNCIONARIO_CRUD",
                    "{\"perfis\":[\"ADMIN\",\"RH\"]}");
        }
        assertThat(status(consultar(rh, "/api/funcionarios"))).isEqualTo(200);
    }

    @Test
    @DisplayName("perfil inventado na configuração de permissões é recusado")
    void perfilInventado() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(
                        status(
                                substituir(
                                        admin,
                                        "/api/permissoes/recursos/FUNCIONARIO_CRUD",
                                        "{\"perfis\":[\"SUPERUSUARIO\"]}")))
                .isEqualTo(400);
    }
}
