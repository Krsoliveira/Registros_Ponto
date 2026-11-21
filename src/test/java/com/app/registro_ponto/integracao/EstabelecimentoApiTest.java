package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Dados do empregador: só o administrador cadastra e consulta. */
class EstabelecimentoApiTest extends IntegracaoBase {

    @Autowired private EstabelecimentoRepositorio estabelecimentos;

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private static String corpo(String nome, String documento) {
        return "{\"nome\":\"%s\",\"documento\":\"%s\",\"endereco\":\"Rua Teste, 100\"}"
                .formatted(nome, documento);
    }

    private String admin() throws Exception {
        return entrar(criarUsuario(Perfil.ADMIN));
    }

    private static String comMascara(String cnpj) {
        return cnpj.substring(0, 2)
                + "."
                + cnpj.substring(2, 5)
                + "."
                + cnpj.substring(5, 8)
                + "/"
                + cnpj.substring(8, 12)
                + "-"
                + cnpj.substring(12);
    }

    @Test
    @DisplayName("administrador cadastra o estabelecimento com CNPJ e a lista o mostra")
    void adminCadastraELista() throws Exception {
        String token = admin();
        String cnpj = CnpjsDeTeste.proximo();

        ResultActions criado =
                enviar(token, "/api/estabelecimentos", corpo("Matriz", comMascara(cnpj)));

        assertThat(status(criado)).isEqualTo(200);
        assertThat(texto(criado)).contains("\"documento\":\"" + cnpj + "\"");
        assertThat(texto(consultar(token, "/api/estabelecimentos?tamanho=100")))
                .contains(cnpj)
                .contains("Matriz");
        assertThat(estabelecimentos.findByDocumento(cnpj)).isPresent();
    }

    @Test
    @DisplayName("aceita o CNPJ alfanumérico do exemplo oficial")
    void cnpjAlfanumerico() throws Exception {
        String token = admin();
        ResultActions criado =
                enviar(token, "/api/estabelecimentos", corpo("Filial", "12.ABC.345/01DE-35"));

        assertThat(status(criado)).isEqualTo(200);
        assertThat(texto(criado)).contains("\"documento\":\"12ABC34501DE35\"");
        assertThat(estabelecimentos.findByDocumento("12ABC34501DE35")).isPresent();
    }

    @Test
    @DisplayName("o empregador pode ser pessoa física, com CPF")
    void empregadorPessoaFisica() throws Exception {
        String token = admin();
        String cpf = CpfsDeTeste.proximo();

        assertThat(status(enviar(token, "/api/estabelecimentos", corpo("MEI", cpf))))
                .isEqualTo(200);
        assertThat(estabelecimentos.findByDocumento(cpf)).isPresent();
    }

    @Test
    @DisplayName("documento inválido, ausente ou repetido é recusado com 400")
    void documentosRecusados() throws Exception {
        String token = admin();
        String cnpj = CnpjsDeTeste.proximo();
        enviar(token, "/api/estabelecimentos", corpo("Primeiro", cnpj));

        assertThat(
                        status(
                                enviar(
                                        token,
                                        "/api/estabelecimentos",
                                        corpo("Segundo", "11222333000180"))))
                .isEqualTo(400);
        assertThat(status(enviar(token, "/api/estabelecimentos", "{\"nome\":\"Sem documento\"}")))
                .isEqualTo(400);
        ResultActions repetido = enviar(token, "/api/estabelecimentos", corpo("Repetido", cnpj));
        assertThat(status(repetido)).isEqualTo(400);
        assertThat(texto(repetido)).isEqualTo("Já existe estabelecimento com esse documento.");
    }

    @Test
    @DisplayName("nome ausente é recusado com 400")
    void nomeAusente() throws Exception {
        String token = admin();

        assertThat(
                        status(
                                enviar(
                                        token,
                                        "/api/estabelecimentos",
                                        "{\"documento\":\"" + CnpjsDeTeste.proximo() + "\"}")))
                .isEqualTo(400);
    }

    @Test
    @DisplayName("administrador atualiza nome e desativa o estabelecimento")
    void atualiza() throws Exception {
        String token = admin();
        String cnpj = CnpjsDeTeste.proximo();
        enviar(token, "/api/estabelecimentos", corpo("Antigo", cnpj));
        Estabelecimento criado = estabelecimentos.findByDocumento(cnpj).orElseThrow();

        ResultActions resposta =
                substituir(
                        token,
                        "/api/estabelecimentos/" + criado.getId(),
                        "{\"nome\":\"Novo nome\",\"ativo\":false}");

        assertThat(status(resposta)).isEqualTo(200);
        Estabelecimento depois = estabelecimentos.findById(criado.getId()).orElseThrow();
        assertThat(depois.getNome()).isEqualTo("Novo nome");
        assertThat(depois.isAtivo()).isFalse();
        assertThat(depois.getDocumento()).isEqualTo(cnpj);
    }

    @Test
    @DisplayName("atualizar estabelecimento inexistente responde 400")
    void atualizaInexistente() throws Exception {
        assertThat(status(substituir(admin(), "/api/estabelecimentos/9999999", "{\"nome\":\"X\"}")))
                .isEqualTo(400);
    }

    @Test
    @DisplayName("RH e funcionário comum não acessam a API do estabelecimento, com corpo válido")
    void soAdministrador() throws Exception {
        Estabelecimento existente = new Estabelecimento();
        existente.setNome("Existente");
        existente.setDocumento(CnpjsDeTeste.proximo());
        existente = estabelecimentos.save(existente);
        String caminho = "/api/estabelecimentos/" + existente.getId();

        for (Perfil perfil : new Perfil[] {Perfil.RH, Perfil.FUNCIONARIO}) {
            String token = entrar(criarUsuario(perfil));

            assertThat(
                            status(
                                    enviar(
                                            token,
                                            "/api/estabelecimentos",
                                            corpo("X", CnpjsDeTeste.proximo()))))
                    .as("POST como %s", perfil)
                    .isEqualTo(403);
            assertThat(status(consultar(token, "/api/estabelecimentos")))
                    .as("GET como %s", perfil)
                    .isEqualTo(403);
            assertThat(status(substituir(token, caminho, "{\"nome\":\"Invasor\"}")))
                    .as("PUT como %s", perfil)
                    .isEqualTo(403);
        }
        assertThat(estabelecimentos.findById(existente.getId()).orElseThrow().getNome())
                .isEqualTo("Existente");
    }

    @Test
    @DisplayName("sem login a API do estabelecimento não responde")
    void semLogin() throws Exception {
        exigirNegado(consultar(null, "/api/estabelecimentos"));
    }

    @Test
    @DisplayName("a listagem respeita o tamanho da página pedido e tem teto de 100")
    void listagemLimitada() throws Exception {
        String token = admin();
        for (int i = 0; i < 3; i++) {
            enviar(token, "/api/estabelecimentos", corpo("Lote " + i, CnpjsDeTeste.proximo()));
        }

        String uma = texto(consultar(token, "/api/estabelecimentos?pagina=0&tamanho=1"));
        String exagerada = texto(consultar(token, "/api/estabelecimentos?tamanho=100000"));

        assertThat(uma.split("\"nome\"", -1).length - 1).isEqualTo(1);
        assertThat(exagerada.split("\"nome\"", -1).length - 1).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName(
            "funcionário pode ser ligado a um estabelecimento existente; inexistente é recusado")
    void funcionarioComEstabelecimento() throws Exception {
        String token = admin();
        Estabelecimento est = new Estabelecimento();
        est.setNome("Sede");
        est.setDocumento(CnpjsDeTeste.proximo());
        est = estabelecimentos.save(est);
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String caminho = "/api/funcionarios/" + alvo.getFuncionario().getId();

        ResultActions ligado =
                substituir(token, caminho, "{\"estabelecimentoId\":" + est.getId() + "}");

        assertThat(status(ligado)).isEqualTo(200);
        assertThat(texto(ligado)).contains("\"estabelecimentoId\":" + est.getId());
        Funcionario salvo = funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow();
        assertThat(salvo.getEstabelecimento().getId()).isEqualTo(est.getId());
        assertThat(status(substituir(token, caminho, "{\"estabelecimentoId\":9999999}")))
                .isEqualTo(400);
    }
}
