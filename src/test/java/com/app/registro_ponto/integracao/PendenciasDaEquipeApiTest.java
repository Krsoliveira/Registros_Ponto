package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** #127: o RH e o admin veem quem da equipe tem marcação incompleta; os demais perfis não. */
class PendenciasDaEquipeApiTest extends IntegracaoBase {

    private static final String ROTA = "/api/ponto/pendencias-da-equipe";

    private MockHttpServletResponse get(String token, String caminho) throws Exception {
        return consultar(token, caminho).andReturn().getResponse();
    }

    private Usuario comEntradaSemSaida(Estabelecimento est) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        return u;
    }

    @Test
    @DisplayName("lista só quem tem pendência, com matrícula, nome e as pendências")
    void listaSoQuemTemPendencia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario pendente = comEntradaSemSaida(est);
        Usuario completo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(completo.getFuncionario(), est, "ENTRADA", 1, "08:00");
        semearMarcacaoEm(completo.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");

        MockHttpServletResponse r = get(entrar(criarUsuario(Perfil.RH)), ROTA);

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentAsString())
                .contains(pendente.getFuncionario().getMatricula())
                .contains("ENTRADA_SEM_SAIDA")
                .doesNotContain(completo.getFuncionario().getMatricula());
        assertThat(r.getHeader("X-Total-Count")).isNotNull();
    }

    @Test
    @DisplayName("o admin também vê; funcionário, auditor e sem login não")
    void quemPodeVer() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        comEntradaSemSaida(est);

        assertThat(get(entrar(criarUsuario(Perfil.ADMIN)), ROTA).getStatus()).isEqualTo(200);
        assertThat(get(entrar(criarUsuario(Perfil.FUNCIONARIO)), ROTA).getStatus()).isEqualTo(403);
        assertThat(get(entrar(criarUsuario(Perfil.AUDITOR)), ROTA).getStatus()).isEqualTo(403);
        assertThat(get(null, ROTA).getStatus()).isIn(401, 403);
    }

    @Test
    @DisplayName("quem resolve a pendência com uma inclusão sai da lista")
    void inclusaoTiraDaLista() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaSemSaida(est);
        String rh = entrar(criarUsuario(Perfil.RH));
        assertThat(get(rh, ROTA + "?tamanho=200").getContentAsString())
                .contains(u.getFuncionario().getMatricula());

        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");

        assertThat(get(rh, ROTA + "?tamanho=200").getContentAsString())
                .doesNotContain(u.getFuncionario().getMatricula());
    }

    @Test
    @DisplayName("funcionário desativado não aparece")
    void desativadoNaoAparece() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = comEntradaSemSaida(est);
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        alterar(admin, "/api/funcionarios/" + u.getFuncionario().getId() + "/desativar");

        assertThat(get(admin, ROTA + "?tamanho=200").getContentAsString())
                .doesNotContain(u.getFuncionario().getMatricula());
    }

    @Test
    @DisplayName("a página respeita o tamanho pedido e o teto")
    void paginacao() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        comEntradaSemSaida(est);
        comEntradaSemSaida(est);
        String rh = entrar(criarUsuario(Perfil.RH));

        MockHttpServletResponse umaSo = get(rh, ROTA + "?pagina=0&tamanho=1");
        MockHttpServletResponse enorme = get(rh, ROTA + "?pagina=0&tamanho=100000");

        assertThat(umaSo.getContentAsString().split("\"matricula\"").length - 1).isEqualTo(1);
        assertThat(Long.parseLong(umaSo.getHeader("X-Total-Count"))).isGreaterThanOrEqualTo(2);
        assertThat(enorme.getStatus()).isEqualTo(200);
    }
}
