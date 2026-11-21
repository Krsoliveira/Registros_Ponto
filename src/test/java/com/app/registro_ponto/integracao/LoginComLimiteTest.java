package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Teste de abuso do login. O IP é o do socket (MockMvc aceita escolher), e cada teste usa faixa
 * própria: o contador é da aplicação inteira e os testes não podem depender uns dos outros.
 */
class LoginComLimiteTest extends IntegracaoBase {

    private static final AtomicInteger FAIXA = new AtomicInteger(1);

    private static String ipNovo() {
        int n = FAIXA.getAndIncrement();
        return "10.200." + (n / 250) + "." + (n % 250 + 1);
    }

    private MockHttpServletResponse login(String ip, String login, String senha, String xff)
            throws Exception {
        MockHttpServletRequestBuilder req =
                post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credenciais(login, senha))
                        .with(r -> {
                            r.setRemoteAddr(ip);
                            return r;
                        });
        if (xff != null) {
            req.header("X-Forwarded-For", xff);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private MockHttpServletResponse login(String ip, String login, String senha) throws Exception {
        return login(ip, login, senha, null);
    }

    private void falhar(String ip, String login, int vezes) throws Exception {
        for (int i = 0; i < vezes; i++) {
            assertThat(login(ip, login, "senha-errada").getStatus()).isEqualTo(401);
        }
    }

    @Test
    @DisplayName("a sexta falha seguida de uma conta recebe 429 com Retry-After")
    void bloqueiaDepoisDeCincoFalhas() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();
        falhar(ip, u.getLogin(), 5);

        MockHttpServletResponse resposta = login(ip, u.getLogin(), "senha-errada");

        assertThat(resposta.getStatus()).isEqualTo(429);
        assertThat(Long.parseLong(resposta.getHeader("Retry-After"))).isBetween(1L, 900L);
        assertThat(resposta.getContentAsString()).contains("Muitas tentativas");
    }

    @Test
    @DisplayName("enquanto bloqueado, nem a senha certa entra")
    void senhaCertaTambemEBarrada() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();
        falhar(ip, u.getLogin(), 5);

        assertThat(login(ip, u.getLogin(), SENHA).getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("conta existente e inexistente recebem exatamente a mesma resposta de bloqueio")
    void bloqueioNaoRevelaSeAContaExiste() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ipExistente = ipNovo();
        String ipInexistente = ipNovo();
        falhar(ipExistente, u.getLogin(), 5);
        falhar(ipInexistente, "conta-que-nao-existe", 5);

        MockHttpServletResponse a = login(ipExistente, u.getLogin(), "x");
        MockHttpServletResponse b = login(ipInexistente, "conta-que-nao-existe", "x");

        assertThat(a.getStatus()).isEqualTo(b.getStatus()).isEqualTo(429);
        assertThat(a.getContentAsString()).isEqualTo(b.getContentAsString());
    }

    @Test
    @DisplayName("X-Forwarded-For forjado não escapa do bloqueio nem cria contador novo")
    void cabecalhoForjadoNaoAjuda() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();
        falhar(ip, u.getLogin(), 5);

        for (int i = 0; i < 5; i++) {
            assertThat(login(ip, u.getLogin(), SENHA, "203.0.113." + i).getStatus()).isEqualTo(429);
        }
    }

    @Test
    @DisplayName("quem entra de outro IP com a senha certa não é bloqueado pelo ataque")
    void outroIpEntra() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        falhar(ipNovo(), u.getLogin(), 5);

        assertThat(login(ipNovo(), u.getLogin(), SENHA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("vinte falhas de um IP com contas diferentes bloqueiam o IP")
    void bloqueiaOIpQueVarreContas() throws Exception {
        String ip = ipNovo();
        for (int i = 0; i < 20; i++) {
            assertThat(login(ip, "varredura-" + System.nanoTime() + i, "x").getStatus())
                    .isEqualTo(401);
        }

        assertThat(login(ip, "outra-conta", "x").getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("trinta falhas de IPs diferentes contra a mesma conta bloqueiam a conta")
    void bloqueiaAtaqueDistribuido() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        for (int i = 0; i < 30; i++) {
            assertThat(login(ipNovo(), u.getLogin(), "x").getStatus()).isEqualTo(401);
        }

        assertThat(login(ipNovo(), u.getLogin(), SENHA).getStatus()).isEqualTo(429);
    }

    @Test
    @DisplayName("um login certo no meio zera as falhas do par")
    void sucessoZera() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String ip = ipNovo();
        falhar(ip, u.getLogin(), 4);

        assertThat(login(ip, u.getLogin(), SENHA).getStatus()).isEqualTo(200);
        falhar(ip, u.getLogin(), 4);

        assertThat(login(ip, u.getLogin(), SENHA).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("corpo sem login nem senha conta como falha e não derruba a aplicação")
    void corpoVazio() throws Exception {
        String ip = ipNovo();
        for (int i = 0; i < 5; i++) {
            int status =
                    mvc.perform(
                                    post("/api/auth/login")
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content("{}")
                                            .with(r -> {
                                                r.setRemoteAddr(ip);
                                                return r;
                                            }))
                            .andReturn()
                            .getResponse()
                            .getStatus();
            assertThat(status).isIn(401, 400);
        }
    }
}
