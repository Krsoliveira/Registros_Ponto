package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Quem tem o CRUD de funcionários (RH) gerencia funcionários comuns, mas não chega ao perfil de
 * administrador nem toma contas de administrador. Os corpos são sempre válidos: o MVC valida o
 * corpo antes do @PreAuthorize.
 */
class EscalonamentoDePrivilegioTest extends IntegracaoBase {

    private static final String SENHA_DO_ATACANTE = "Tomada-de-conta-1";
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String matriculaNova() {
        return "ESC" + SEQUENCIA.incrementAndGet();
    }

    private static String novoFuncionario(String matricula, String perfil) {
        return ("{\"matricula\":\"%s\",\"nome\":\"Novo %s\",\"turno\":\"Comercial\","
                        + "\"cargaHorariaSemanal\":40,\"senha\":\"Senha-nova-1\","
                        + "\"cpf\":\"%s\",\"perfil\":\"%s\"}")
                .formatted(matricula, matricula, CpfsDeTeste.proximo(), perfil);
    }

    private static String idDe(Usuario u) {
        return String.valueOf(u.getFuncionario().getId());
    }

    @Test
    @DisplayName("RH não consegue criar um usuário administrador")
    void rhNaoCriaAdministrador() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = matriculaNova();

        int resposta = status(enviar(rh, "/api/funcionarios", novoFuncionario(matricula, "ADMIN")));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(matricula)).isEmpty();
        assertThat(funcionarios.findByMatricula(matricula)).isEmpty();
    }

    @Test
    @DisplayName("RH não consegue promover a si mesmo a administrador")
    void rhNaoSePromove() throws Exception {
        Usuario rh = criarUsuario(Perfil.RH);

        int resposta =
                status(
                        substituir(
                                entrar(rh),
                                "/api/funcionarios/" + idDe(rh),
                                "{\"perfil\":\"ADMIN\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(rh.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.RH);
    }

    @Test
    @DisplayName("RH não consegue promover outro funcionário a administrador")
    void rhNaoPromoveOutro() throws Exception {
        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);
        String rh = entrar(criarUsuario(Perfil.RH));

        int resposta =
                status(
                        substituir(
                                rh, "/api/funcionarios/" + idDe(comum), "{\"perfil\":\"ADMIN\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(comum.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.FUNCIONARIO);
    }

    @Test
    @DisplayName("RH não consegue alterar o próprio perfil")
    void rhNaoAlteraOProprioPerfil() throws Exception {
        Usuario rh = criarUsuario(Perfil.RH);

        int resposta =
                status(
                        substituir(
                                entrar(rh),
                                "/api/funcionarios/" + idDe(rh),
                                "{\"perfil\":\"FUNCIONARIO\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(rh.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.RH);
    }

    @Test
    @DisplayName("RH não consegue redefinir a senha de um administrador")
    void rhNaoRedefineSenhaDeAdministrador() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String rh = entrar(criarUsuario(Perfil.RH));
        String hashAntes = usuarios.findByLogin(admin.getLogin()).orElseThrow().getSenha();

        int resposta =
                status(
                        alterar(
                                rh,
                                "/api/funcionarios/" + idDe(admin) + "/senha",
                                "{\"novaSenha\":\"" + SENHA_DO_ATACANTE + "\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(admin.getLogin()).orElseThrow().getSenha())
                .isEqualTo(hashAntes);
    }

    @Test
    @DisplayName("RH não consegue desativar um administrador")
    void rhNaoDesativaAdministrador() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String rh = entrar(criarUsuario(Perfil.RH));

        int resposta = status(alterar(rh, "/api/funcionarios/" + idDe(admin) + "/desativar"));

        assertThat(resposta).isEqualTo(403);
        assertThat(usuarios.findByLogin(admin.getLogin()).orElseThrow().isAtivo()).isTrue();
        assertThat(funcionarios.findById(admin.getFuncionario().getId()).orElseThrow().isAtivo())
                .isTrue();
    }

    @Test
    @DisplayName("RH não consegue alterar os dados de um administrador")
    void rhNaoAlteraDadosDeAdministrador() throws Exception {
        Usuario admin = criarUsuario(Perfil.ADMIN);
        String rh = entrar(criarUsuario(Perfil.RH));
        String nomeAntes = admin.getFuncionario().getNome();

        int resposta =
                status(
                        substituir(
                                rh,
                                "/api/funcionarios/" + idDe(admin),
                                "{\"nome\":\"Nome trocado pelo RH\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(funcionarios.findById(admin.getFuncionario().getId()).orElseThrow().getNome())
                .isEqualTo(nomeAntes);
    }

    @Test
    @DisplayName("RH continua gerenciando funcionários comuns")
    void rhGerenciaFuncionariosComuns() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = matriculaNova();

        assertThat(
                        status(
                                enviar(
                                        rh,
                                        "/api/funcionarios",
                                        novoFuncionario(matricula, "FUNCIONARIO"))))
                .isEqualTo(200);
        Funcionario criado = funcionarios.findByMatricula(matricula).orElseThrow();
        String caminho = "/api/funcionarios/" + criado.getId();

        assertThat(status(substituir(rh, caminho, "{\"nome\":\"Nome corrigido\"}"))).isEqualTo(200);
        assertThat(status(alterar(rh, caminho + "/senha", "{\"novaSenha\":\"Outra-senha-1\"}")))
                .isEqualTo(200);
        assertThat(status(alterar(rh, caminho + "/desativar"))).isEqualTo(200);
        assertThat(status(alterar(rh, caminho + "/ativar"))).isEqualTo(200);
        assertThat(funcionarios.findById(criado.getId()).orElseThrow().getNome())
                .isEqualTo("Nome corrigido");
    }

    @Test
    @DisplayName("administrador cria e promove administradores")
    void administradorCriaEPromoveAdministradores() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String matricula = matriculaNova();

        assertThat(status(enviar(admin, "/api/funcionarios", novoFuncionario(matricula, "ADMIN"))))
                .isEqualTo(200);
        assertThat(usuarios.findByLogin(matricula).orElseThrow().getPerfil())
                .isEqualTo(Perfil.ADMIN);

        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);
        assertThat(
                        status(
                                substituir(
                                        admin,
                                        "/api/funcionarios/" + idDe(comum),
                                        "{\"perfil\":\"ADMIN\"}")))
                .isEqualTo(200);
        assertThat(usuarios.findByLogin(comum.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.ADMIN);
    }

    @Test
    @DisplayName("administrador redefine a senha e desativa outro administrador")
    void administradorGerenciaOutroAdministrador() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Usuario outro = criarUsuario(Perfil.ADMIN);
        String hashAntes = usuarios.findByLogin(outro.getLogin()).orElseThrow().getSenha();
        String caminho = "/api/funcionarios/" + idDe(outro);

        assertThat(
                        status(
                                alterar(
                                        admin,
                                        caminho + "/senha",
                                        "{\"novaSenha\":\"Senha-trocada-1\"}")))
                .isEqualTo(200);
        assertThat(usuarios.findByLogin(outro.getLogin()).orElseThrow().getSenha())
                .isNotEqualTo(hashAntes);
        assertThat(status(alterar(admin, caminho + "/desativar"))).isEqualTo(200);
        assertThat(usuarios.findByLogin(outro.getLogin()).orElseThrow().isAtivo()).isFalse();
    }

    // ── contas RH: só o ADMIN as cria, promove e redefine a senha (#196) ──

    @Test
    @DisplayName("RH e funcionário com o cadastro não criam nem promovem conta RH")
    void soAdminCriaOuPromoveRh() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        comCadastroParaFuncionario(
                admin,
                () -> {
                    for (Perfil chamador : new Perfil[] {Perfil.RH, Perfil.FUNCIONARIO}) {
                        String token = entrar(criarUsuario(chamador));
                        String matricula = matriculaNova();
                        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);

                        assertThat(
                                        status(
                                                enviar(
                                                        token,
                                                        "/api/funcionarios",
                                                        novoFuncionario(matricula, "RH"))))
                                .as("criar como %s", chamador)
                                .isEqualTo(403);
                        assertThat(
                                        status(
                                                substituir(
                                                        token,
                                                        "/api/funcionarios/" + idDe(comum),
                                                        "{\"perfil\":\"RH\"}")))
                                .as("promover como %s", chamador)
                                .isEqualTo(403);

                        assertThat(usuarios.findByLogin(matricula)).isEmpty();
                        assertThat(funcionarios.findByMatricula(matricula)).isEmpty();
                        assertThat(perfilDe(comum)).isEqualTo(Perfil.FUNCIONARIO);
                    }
                });
    }

    @Test
    @DisplayName("ninguém além do ADMIN redefine a senha de uma conta RH, por nenhum dos caminhos")
    void soAdminRedefineSenhaDeRh() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        comCadastroParaFuncionario(
                admin,
                () -> {
                    for (Perfil chamador : new Perfil[] {Perfil.RH, Perfil.FUNCIONARIO}) {
                        String token = entrar(criarUsuario(chamador));
                        Usuario alvo = criarUsuario(Perfil.RH);
                        String caminho = "/api/funcionarios/" + idDe(alvo);
                        String hashAntes = hashDe(alvo);
                        String nomeAntes = alvo.getFuncionario().getNome();
                        String senha = "{\"novaSenha\":\"" + SENHA_DO_ATACANTE + "\"}";

                        assertThat(status(alterar(token, caminho + "/senha", senha)))
                                .isEqualTo(403);
                        assertThat(status(enviar(token, caminho + "/senha-provisoria", "")))
                                .isEqualTo(403);
                        assertThat(
                                        status(
                                                substituir(
                                                        token,
                                                        caminho,
                                                        "{\"nome\":\"Trocado\",\"novaSenha\":\""
                                                                + SENHA_DO_ATACANTE
                                                                + "\"}")))
                                .isEqualTo(403);

                        assertThat(hashDe(alvo)).isEqualTo(hashAntes);
                        assertThat(
                                        funcionarios
                                                .findById(alvo.getFuncionario().getId())
                                                .orElseThrow()
                                                .getNome())
                                .isEqualTo(nomeAntes);
                    }
                });
    }

    @Test
    @DisplayName("rebaixar a conta RH para depois redefinir a senha também é recusado")
    void rhNaoRebaixaOutroRh() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        Usuario alvo = criarUsuario(Perfil.RH);

        int resposta =
                status(
                        substituir(
                                rh,
                                "/api/funcionarios/" + idDe(alvo),
                                "{\"perfil\":\"FUNCIONARIO\"}"));

        assertThat(resposta).isEqualTo(403);
        assertThat(perfilDe(alvo)).isEqualTo(Perfil.RH);
    }

    @Test
    @DisplayName("RH continua corrigindo os dados de outro RH, mesmo reenviando o perfil atual")
    void rhCorrigeDadosDeOutroRh() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        Usuario alvo = criarUsuario(Perfil.RH);

        int resposta =
                status(
                        substituir(
                                rh,
                                "/api/funcionarios/" + idDe(alvo),
                                "{\"nome\":\"Nome corrigido\",\"perfil\":\"RH\"}"));

        assertThat(resposta).isEqualTo(200);
    }

    @Test
    @DisplayName("o ADMIN cria, promove e redefine a senha de contas RH")
    void adminAdministraContasRh() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String matricula = matriculaNova();
        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);

        assertThat(status(enviar(admin, "/api/funcionarios", novoFuncionario(matricula, "RH"))))
                .isEqualTo(200);
        assertThat(
                        status(
                                substituir(
                                        admin,
                                        "/api/funcionarios/" + idDe(comum),
                                        "{\"perfil\":\"RH\"}")))
                .isEqualTo(200);
        assertThat(
                        status(
                                enviar(
                                        admin,
                                        "/api/funcionarios/" + idDe(comum) + "/senha-provisoria",
                                        "")))
                .isEqualTo(200);
        assertThat(perfilDe(comum)).isEqualTo(Perfil.RH);
    }

    private interface Cenario {
        void executar() throws Exception;
    }

    /** O administrador pode dar o cadastro ao funcionário; a permissão volta ao padrão no fim. */
    private void comCadastroParaFuncionario(String admin, Cenario cenario) throws Exception {
        String recurso = "/api/permissoes/recursos/FUNCIONARIO_CRUD";
        substituir(admin, recurso, "{\"perfis\":[\"ADMIN\",\"RH\",\"FUNCIONARIO\"]}");
        try {
            cenario.executar();
        } finally {
            substituir(admin, recurso, "{\"perfis\":[\"ADMIN\",\"RH\"]}");
        }
    }

    private Perfil perfilDe(Usuario u) {
        return usuarios.findByLogin(u.getLogin()).orElseThrow().getPerfil();
    }

    private String hashDe(Usuario u) {
        return usuarios.findByLogin(u.getLogin()).orElseThrow().getSenha();
    }
}
