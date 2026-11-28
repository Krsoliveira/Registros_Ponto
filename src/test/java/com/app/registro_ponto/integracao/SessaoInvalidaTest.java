package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.seguranca.JwtUtil;
import io.jsonwebtoken.Jwts;
import java.util.Date;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Sem autenticação válida a API responde 401 (a tela volta ao login); 403 é só para quem está
 * autenticado sem permissão e para a senha provisória.
 */
class SessaoInvalidaTest extends IntegracaoBase {

    private static final String ROTA = "/api/ponto/registros";
    private static final String MENSAGEM = "Sessão expirada ou inválida";

    @Autowired private JwtUtil jwtUtil;
    @Autowired private ConexaoDoDono dono;

    private MockHttpServletResponse pedir(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private static void exigirNaoAutenticado(MockHttpServletResponse r, String caso)
            throws Exception {
        assertThat(r.getStatus()).as(caso).isEqualTo(401);
        assertThat(r.getHeader("WWW-Authenticate")).as(caso).isEqualTo("Bearer");
        assertThat(r.getContentAsString()).as(caso).contains(MENSAGEM);
    }

    @Test
    @DisplayName("sem token: 401 com WWW-Authenticate e a explicação")
    void semToken() throws Exception {
        exigirNaoAutenticado(pedir(null, ROTA), "sem token");
    }

    @Test
    @DisplayName("token adulterado ou de outra chave: 401")
    void tokenInvalido() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));
        int meio = token.length() / 2;
        char trocado = token.charAt(meio) == 'A' ? 'B' : 'A';
        String adulterado = token.substring(0, meio) + trocado + token.substring(meio + 1);

        exigirNaoAutenticado(pedir(adulterado, ROTA), "adulterado");
        exigirNaoAutenticado(pedir("nao-e-um-jwt", ROTA), "lixo");
    }

    @Test
    @DisplayName("token vencido: 401")
    void tokenVencido() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        SecretKey chave = (SecretKey) ReflectionTestUtils.getField(jwtUtil, "chaveAssinatura");
        long agora = System.currentTimeMillis();
        String vencido =
                Jwts.builder()
                        .subject(u.getLogin())
                        .issuedAt(new Date(agora - 120_000))
                        .expiration(new Date(agora - 60_000))
                        .signWith(chave)
                        .compact();

        exigirNaoAutenticado(pedir(vencido, ROTA), "vencido");
    }

    @Test
    @DisplayName("token de conta desativada ou de usuário apagado: 401")
    void contaQueNaoValeMais() throws Exception {
        Usuario desativado = criarUsuario(Perfil.FUNCIONARIO);
        String tokenDoDesativado = entrar(desativado);
        // Recarrega: o objeto criado antes do login não tem a sessão aberta por ele.
        Usuario recarregado = usuarios.findById(desativado.getId()).orElseThrow();
        recarregado.setAtivo(false);
        usuarios.save(recarregado);
        Usuario apagado = criarUsuario(Perfil.FUNCIONARIO);
        String tokenDoApagado = entrar(apagado);
        dono.jdbc().update("DELETE FROM usuarios WHERE id = ?", apagado.getId());

        exigirNaoAutenticado(pedir(tokenDoDesativado, ROTA), "desativado");
        exigirNaoAutenticado(pedir(tokenDoApagado, ROTA), "apagado");
    }

    @Test
    @DisplayName("autenticado sem permissão continua 403, sem a mensagem de sessão")
    void semPermissaoContinua403() throws Exception {
        MockHttpServletResponse r =
                pedir(entrar(criarUsuario(Perfil.FUNCIONARIO)), "/api/funcionarios");

        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getContentAsString()).doesNotContain(MENSAGEM);
    }

    @Test
    @DisplayName("senha provisória continua 403 com o código SENHA_PROVISORIA")
    void senhaProvisoriaContinua403() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);
        Usuario recarregado = usuarios.findById(u.getId()).orElseThrow();
        recarregado.setSenhaProvisoria(true);
        usuarios.save(recarregado);

        MockHttpServletResponse r = pedir(token, ROTA);

        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(r.getContentAsString()).contains("SENHA_PROVISORIA");
    }

    @Test
    @DisplayName(
            "o 401 leva o id da requisição, os cabeçalhos de segurança e o CORS da origem liberada")
    void respostaCompleta() throws Exception {
        MockHttpServletResponse r =
                mvc.perform(get(ROTA).header("Origin", PostgresTestConfig.ORIGEM_PERMITIDA))
                        .andReturn()
                        .getResponse();

        assertThat(r.getStatus()).isEqualTo(401);
        assertThat(r.getHeader("X-Request-Id")).isNotBlank();
        assertThat(r.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.getHeader("Access-Control-Allow-Origin"))
                .isEqualTo(PostgresTestConfig.ORIGEM_PERMITIDA);
    }
}
