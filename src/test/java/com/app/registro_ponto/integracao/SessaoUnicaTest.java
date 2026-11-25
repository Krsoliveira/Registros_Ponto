package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.seguranca.JwtUtil;
import io.jsonwebtoken.Jwts;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/** Uma sessão por usuário: o último login derruba o anterior; Sair encerra a sessão no servidor. */
@ExtendWith(OutputCaptureExtension.class)
class SessaoUnicaTest extends IntegracaoBase {

    private static final String ROTA = "/api/ponto/registros";

    @Autowired private JwtUtil jwtUtil;

    private MockHttpServletResponse pedir(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private MockHttpServletResponse sair(String token) throws Exception {
        return enviar(token, "/api/auth/sair", "{}").andReturn().getResponse();
    }

    @Test
    @DisplayName("entrar de novo derruba a sessão anterior, que recebe 401 com o motivo")
    void ultimoLoginDerrubaOAnterior() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String primeiro = entrar(u);
        assertThat(pedir(primeiro, ROTA).getStatus()).isEqualTo(200);

        String segundo = entrar(u);

        MockHttpServletResponse derrubado = pedir(primeiro, ROTA);
        assertThat(derrubado.getStatus()).isEqualTo(401);
        assertThat(derrubado.getContentAsString())
                .contains("\"codigo\":\"SESSAO_SUBSTITUIDA\"")
                .contains("entrou em outro aparelho");
        assertThat(pedir(segundo, ROTA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("vale para todos os perfis, inclusive o administrador")
    void todosOsPerfis() throws Exception {
        for (Perfil perfil : Perfil.values()) {
            Usuario u = criarUsuario(perfil);
            String primeiro = entrar(u);
            entrar(u);

            assertThat(pedir(primeiro, "/api/permissoes/minhas").getStatus())
                    .as(perfil.name())
                    .isEqualTo(401);
        }
    }

    @Test
    @DisplayName("Sair encerra a sessão no servidor: o mesmo token deixa de valer na hora")
    void sairEncerraASessao() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);

        assertThat(sair(token).getStatus()).isEqualTo(204);

        MockHttpServletResponse depois = pedir(token, ROTA);
        assertThat(depois.getStatus()).isEqualTo(401);
        assertThat(depois.getContentAsString()).contains("\"codigo\":\"SESSAO_INVALIDA\"");
        assertThat(pedir(entrar(u), ROTA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Sair sem sessão válida responde 204, sem revelar nada")
    void sairSemSessao() throws Exception {
        assertThat(sair(null).getStatus()).isEqualTo(204);
        assertThat(sair("token-qualquer").getStatus()).isEqualTo(204);
    }

    @Test
    @DisplayName("quem está com senha provisória consegue sair")
    void sairComSenhaProvisoria() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);
        Usuario recarregado = usuarios.findById(u.getId()).orElseThrow();
        recarregado.setSenhaProvisoria(true);
        usuarios.save(recarregado);

        assertThat(sair(token).getStatus()).isEqualTo(204);
        assertThat(usuarios.findById(u.getId()).orElseThrow().getSessaoAtual()).isNull();
    }

    @Test
    @DisplayName("a troca de senha abre uma sessão nova e a anterior cai")
    void trocaDeSenhaAbreSessaoNova() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String antigo = entrar(u);
        // O iat tem precisão de segundo (a troca também derruba pelo instante): outro segundo.
        Thread.sleep(1100);

        String resposta =
                enviar(
                                antigo,
                                "/api/auth/trocar-senha",
                                "{\"senhaAtual\":\"%s\",\"novaSenha\":\"%s\"}"
                                        .formatted(SENHA, "Outra-frase-longa-9"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String novo = resposta.replaceAll(".*\"token\":\"([^\"]+)\".*", "$1");

        assertThat(pedir(antigo, ROTA).getStatus()).isEqualTo(401);
        assertThat(pedir(novo, ROTA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("token emitido sem sessão (antes da sessão única) é recusado")
    void tokenSemSessao() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        entrar(u);
        SecretKey chave = (SecretKey) ReflectionTestUtils.getField(jwtUtil, "chaveAssinatura");
        long agora = System.currentTimeMillis();
        String semSessao =
                Jwts.builder()
                        .subject(u.getLogin())
                        .issuedAt(new Date(agora))
                        .expiration(new Date(agora + 60_000))
                        .signWith(chave)
                        .compact();

        assertThat(pedir(semSessao, ROTA).getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("o log registra que um login encerrou a sessão anterior, só com o id do usuário")
    void eventoNoLog(CapturedOutput saida) throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        entrar(u);
        entrar(u);

        assertThat(saida.getAll())
                .contains("SESSAO_SUBSTITUIDA: novo login do usuário " + u.getId())
                .doesNotContain("\"login\":\"" + u.getLogin() + "\"");
    }
}
