package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import io.jsonwebtoken.Jwts;
import java.util.Date;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/** Tentativas de entrar sem credencial válida ou com credencial forjada. */
class AutenticacaoAbusoTest extends IntegracaoBase {

    private static final String ROTA_PROTEGIDA = "/api/ponto/registros";

    @Test
    @DisplayName("sem token nenhuma rota protegida responde")
    void semToken() throws Exception {
        exigirNegado(consultar(null, ROTA_PROTEGIDA));
    }

    @Test
    @DisplayName("token válido abre a rota (controle do experimento)")
    void tokenValidoAbre() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(consultar(token, ROTA_PROTEGIDA).andReturn().getResponse().getStatus())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("token com a assinatura alterada é recusado")
    void assinaturaAdulterada() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));
        int meio = token.length() - 10;
        char trocado = token.charAt(meio) == 'A' ? 'B' : 'A';
        String adulterado = token.substring(0, meio) + trocado + token.substring(meio + 1);

        exigirNegado(consultar(adulterado, ROTA_PROTEGIDA));
    }

    @Test
    @DisplayName("token assinado com outra chave é recusado")
    void outraChave() throws Exception {
        Usuario u = criarUsuario(Perfil.ADMIN);
        String forjado =
                Jwts.builder()
                        .subject(u.getLogin())
                        .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                        .signWith(Jwts.SIG.HS256.key().build())
                        .compact();

        exigirNegado(consultar(forjado, ROTA_PROTEGIDA));
    }

    @Test
    @DisplayName("token sem assinatura (alg none) é recusado")
    void semAssinatura() throws Exception {
        Usuario u = criarUsuario(Perfil.ADMIN);
        String semAssinatura =
                Jwts.builder()
                        .subject(u.getLogin())
                        .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                        .compact();

        exigirNegado(consultar(semAssinatura, ROTA_PROTEGIDA));
    }

    @Test
    @DisplayName("esquema de autorização diferente de Bearer é ignorado")
    void esquemaDiferente() throws Exception {
        int status =
                mvc.perform(get(ROTA_PROTEGIDA).header("Authorization", "Basic YWRtaW46YWRtaW4="))
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isIn(401, 403);
    }

    @Test
    @DisplayName("login com senha errada e com usuário inexistente dão a mesma resposta")
    void loginNaoRevelaSeOUsuarioExiste() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        MvcResult senhaErrada =
                mvc.perform(
                                post("/api/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(credenciais(u.getLogin(), "senha-errada")))
                        .andReturn();
        MvcResult inexistente =
                mvc.perform(
                                post("/api/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(credenciais("nao-existe-xyz", "qualquer")))
                        .andReturn();

        assertThat(senhaErrada.getResponse().getStatus()).isEqualTo(401);
        assertThat(inexistente.getResponse().getStatus()).isEqualTo(401);
        assertThat(senhaErrada.getResponse().getContentAsString())
                .isEqualTo(inexistente.getResponse().getContentAsString());
    }
}
