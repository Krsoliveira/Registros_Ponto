package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** #79a: o auditor é somente leitura, e só o ADMIN cria ou altera um auditor. */
class PerfilAuditorTest extends IntegracaoBase {

    /**
     * Rotas de autenticação: valem para qualquer pessoa, inclusive o auditor. O pedido "esqueci
     * minha senha" é público (feito antes do login) e só abre um pedido na fila do RH; não grava
     * nada em nome de quem chama.
     */
    private static final Set<String> ROTAS_LIBERADAS_AO_AUDITOR =
            Set.of(
                    "/api/auth/login",
                    "/api/auth/trocar-senha",
                    "/api/auth/sair",
                    "/api/auth/esqueci-senha");

    // Só as rotas da API: o Actuator registra outro mapeamento, com os endpoints de saúde.
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mapeamentos;

    @Autowired private ConexaoDoDono dono;

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static String cadastro(String matricula, String perfil) {
        return "{\"matricula\":\"%s\",\"nome\":\"Pessoa %s\",\"cpf\":\"%s\",\"perfil\":\"%s\"}"
                .formatted(matricula, matricula, CpfsDeTeste.proximo(), perfil);
    }

    private String loginComo(String login, String senha) throws Exception {
        return texto(enviar(null, "/api/auth/login", credenciais(login, senha)));
    }

    // ── criação e alteração ─────────────────────────────────────

    @Test
    @DisplayName("o ADMIN cadastra um auditor, com senha provisória gerada")
    void adminCriaAuditor() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String matricula = "AU" + System.nanoTime();

        ResultActions r = enviar(admin, "/api/funcionarios", cadastro(matricula, "AUDITOR"));

        assertThat(status(r)).isEqualTo(200);
        assertThat(texto(r)).contains("\"perfil\":\"AUDITOR\"").contains("senhaProvisoria");
        assertThat(usuarios.findByLogin(matricula).orElseThrow().getPerfil())
                .isEqualTo(Perfil.AUDITOR);
    }

    @Test
    @DisplayName("RH e funcionário não criam auditor")
    void outrosNaoCriamAuditor() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        String matricula = "AX" + System.nanoTime();

        assertThat(status(enviar(rh, "/api/funcionarios", cadastro(matricula, "AUDITOR"))))
                .isEqualTo(403);
        assertThat(
                        status(
                                enviar(
                                        entrar(criarUsuario(Perfil.FUNCIONARIO)),
                                        "/api/funcionarios",
                                        cadastro(matricula, "AUDITOR"))))
                .isEqualTo(403);
        assertThat(usuarios.findByLogin(matricula)).isEmpty();
    }

    @Test
    @DisplayName("RH não promove ninguém a auditor, nem altera, redefine ou desativa um auditor")
    void rhNaoMexeEmAuditor() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        Usuario auditor = criarUsuario(Perfil.AUDITOR);
        Usuario comum = criarUsuario(Perfil.FUNCIONARIO);
        String doAuditor = "/api/funcionarios/" + auditor.getFuncionario().getId();
        String doComum = "/api/funcionarios/" + comum.getFuncionario().getId();

        assertThat(status(substituir(rh, doComum, "{\"perfil\":\"AUDITOR\"}"))).isEqualTo(403);
        assertThat(status(substituir(rh, doAuditor, "{\"nome\":\"Outro Nome\"}"))).isEqualTo(403);
        assertThat(
                        status(
                                alterar(
                                        rh,
                                        doAuditor + "/senha",
                                        "{\"novaSenha\":\"tomando-a-conta-1\"}")))
                .isEqualTo(403);
        assertThat(status(alterar(rh, doAuditor + "/desativar"))).isEqualTo(403);
        assertThat(usuarios.findByLogin(comum.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.FUNCIONARIO);
        assertThat(usuarios.findByLogin(auditor.getLogin()).orElseThrow().isAtivo()).isTrue();
    }

    @Test
    @DisplayName("o ADMIN pode alterar e desativar um auditor")
    void adminMexeEmAuditor() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        Usuario auditor = criarUsuario(Perfil.AUDITOR);

        assertThat(
                        status(
                                alterar(
                                        admin,
                                        "/api/funcionarios/"
                                                + auditor.getFuncionario().getId()
                                                + "/desativar")))
                .isEqualTo(200);
        assertThat(usuarios.findByLogin(auditor.getLogin()).orElseThrow().isAtivo()).isFalse();
    }

    @Test
    @DisplayName("o auditor entra e é levado a trocar a senha provisória como os demais")
    void auditorTrocaSenha() throws Exception {
        Usuario auditor = criarUsuario(Perfil.AUDITOR);
        auditor.setSenhaProvisoria(true);
        usuarios.save(auditor);

        assertThat(loginComo(auditor.getLogin(), SENHA))
                .contains("\"perfil\":\"AUDITOR\"")
                .contains("\"precisaTrocarSenha\":true");
        String token = entrar(auditor);
        assertThat(
                        status(
                                enviar(
                                        token,
                                        "/api/auth/trocar-senha",
                                        "{\"senhaAtual\":\"%s\",\"novaSenha\":\"frase-longa-do-auditor\"}"
                                                .formatted(SENHA))))
                .isEqualTo(200);
    }

    // ── somente leitura: a matriz de todas as rotas de escrita ──

    private record Rota(HttpMethod metodo, String caminho) {}

    private List<Rota> rotasDeEscrita() {
        List<Rota> rotas = new ArrayList<>();
        for (var entrada : mapeamentos.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entrada.getKey();
            HandlerMethod metodo = entrada.getValue();
            if (!metodo.getBeanType().getPackageName().startsWith("com.app.registro_ponto")
                    || info.getPathPatternsCondition() == null) {
                continue;
            }
            for (String padrao : info.getPathPatternsCondition().getPatternValues()) {
                if (!padrao.startsWith("/api/")) {
                    continue;
                }
                var metodos = info.getMethodsCondition().getMethods();
                for (var m : metodos) {
                    if (m != org.springframework.web.bind.annotation.RequestMethod.GET
                            && m != org.springframework.web.bind.annotation.RequestMethod.OPTIONS
                            && m != org.springframework.web.bind.annotation.RequestMethod.HEAD) {
                        rotas.add(
                                new Rota(
                                        HttpMethod.valueOf(m.name()),
                                        padrao.replaceAll("\\{[^/]+}", "1")));
                    }
                }
            }
        }
        return rotas;
    }

    @Test
    @DisplayName(
            "toda rota de escrita da API responde 403 ao auditor (menos login e troca de senha)")
    void auditorNaoEscreveEmRotaNenhuma() throws Exception {
        String token = entrar(criarUsuario(Perfil.AUDITOR));
        List<Rota> rotas = rotasDeEscrita();

        // a lista não pode estar vazia por engano: a API tem mais de dez rotas de escrita
        assertThat(rotas).hasSizeGreaterThan(10);
        for (Rota rota : rotas) {
            if (ROTAS_LIBERADAS_AO_AUDITOR.contains(rota.caminho())) {
                continue;
            }
            int status =
                    mvc.perform(
                                    request(rota.metodo(), rota.caminho())
                                            .header("Authorization", "Bearer " + token)
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content("{}"))
                            .andReturn()
                            .getResponse()
                            .getStatus();
            assertThat(status)
                    .as("%s %s como AUDITOR", rota.metodo(), rota.caminho())
                    .isEqualTo(403);
        }
    }

    @Test
    @DisplayName("controle do experimento: as mesmas rotas não dão 403 para o ADMIN")
    void adminPassaDaSeguranca() throws Exception {
        String token = entrar(criarUsuario(Perfil.ADMIN));
        Rota rota = new Rota(HttpMethod.PUT, "/api/estabelecimentos/1");

        int status =
                mvc.perform(
                                request(rota.metodo(), rota.caminho())
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{}"))
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isNotEqualTo(403);
    }

    @Test
    @DisplayName(
            "o auditor não lê as telas de gestão (cadastro, estabelecimentos, painel, permissões)")
    void auditorNaoLeGestao() throws Exception {
        String token = entrar(criarUsuario(Perfil.AUDITOR));

        for (String rota :
                new String[] {
                    "/api/funcionarios",
                    "/api/estabelecimentos",
                    "/api/estabelecimentos/opcoes",
                    "/api/cargos",
                    "/api/dashboard/admin",
                    "/api/dashboard/funcionario",
                    "/api/permissoes/recursos/FUNCIONARIO_CRUD"
                }) {
            assertThat(status(consultar(token, rota))).as("GET %s", rota).isEqualTo(403);
        }
        assertThat(texto(consultar(token, "/api/permissoes/minhas"))).contains("[]");
    }

    // ── a matriz de permissões não concede cadastro ao auditor ──

    @Test
    @DisplayName("a tela de permissões não oferece o auditor, e conceder cadastro a ele é recusado")
    void matrizNaoConcedeAoAuditor() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(texto(consultar(admin, "/api/permissoes/recursos/FUNCIONARIO_CRUD")))
                .doesNotContain("AUDITOR");
        ResultActions r =
                substituir(
                        admin,
                        "/api/permissoes/recursos/FUNCIONARIO_CRUD",
                        "{\"perfis\":[\"ADMIN\",\"RH\",\"AUDITOR\"]}");

        assertThat(status(r)).isEqualTo(400);
        assertThat(texto(r)).contains("somente leitura");
    }

    @Test
    @DisplayName("o banco recusa uma permissão de cadastro para o auditor, mesmo por SQL")
    void bancoRecusaPermissaoDoAuditor() {
        assertThatThrownBy(() ->
                        dono.jdbc()
                                .update(
                                        "INSERT INTO permissoes_perfil (recurso, perfil, permitido)"
                                                + " VALUES ('FUNCIONARIO_CRUD', 'AUDITOR', TRUE)"))
                .hasMessageContaining("ck_permissoes_perfil");
    }

    @Test
    @DisplayName("o banco aceita o perfil AUDITOR em usuarios e recusa um perfil inventado")
    void bancoAceitaSoPerfisConhecidos() {
        Usuario auditor = criarUsuario(Perfil.AUDITOR);

        assertThat(usuarios.findByLogin(auditor.getLogin()).orElseThrow().getPerfil())
                .isEqualTo(Perfil.AUDITOR);
        assertThatThrownBy(() ->
                        dono.jdbc()
                                .update(
                                        "UPDATE usuarios SET perfil = 'SUPER' WHERE id = ?",
                                        auditor.getId()))
                .hasMessageContaining("ck_usuarios_perfil");
    }
}
