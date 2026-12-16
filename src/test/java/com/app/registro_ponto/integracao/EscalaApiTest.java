package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.EscalaServico;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Cadastro de escalas por estabelecimento: só quem gerencia grava, cada um lê o que é seu, e os
 * horários seguem a ordem.
 */
class EscalaApiTest extends IntegracaoBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();
    private static final String MENSAGEM_NOME_REPETIDO =
            "Já existe uma escala ativa com esse nome.";

    @Autowired private DataSource fonte;

    private static String nomeNovo() {
        return "Escala " + SEQUENCIA.incrementAndGet();
    }

    private static String corpo(long estabelecimento, String nome) {
        return TrilhaDasEscalasTest.corpo(
                estabelecimento, nome, "08:00", "12:00", "13:00", "17:00");
    }

    private static MockHttpServletResponse resposta(ResultActions acao) throws Exception {
        return acao.andReturn().getResponse();
    }

    private long criar(String token, long estabelecimento, String nome) throws Exception {
        MockHttpServletResponse r =
                resposta(enviar(token, "/api/escalas", corpo(estabelecimento, nome)));
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return JSON.readTree(r.getContentAsString()).get("id").asLong();
    }

    private JsonNode listar(String token, long estabelecimento) throws Exception {
        MockHttpServletResponse r =
                resposta(consultar(token, "/api/escalas?estabelecimentoId=" + estabelecimento));
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return JSON.readTree(r.getContentAsString());
    }

    @Test
    @DisplayName("o RH cria a escala e ela aparece na lista do estabelecimento, com os horários")
    void rhCriaELista() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String nome = nomeNovo();

        long id = criar(token, estabelecimento, nome);

        JsonNode criada = null;
        for (JsonNode item : listar(token, estabelecimento)) {
            if (item.get("id").asLong() == id) {
                criada = item;
            }
        }
        assertThat(criada).isNotNull();
        assertThat(criada.get("estabelecimentoId").asLong()).isEqualTo(estabelecimento);
        assertThat(criada.get("nome").asText()).isEqualTo(nome);
        assertThat(criada.get("entrada").asText()).isEqualTo("08:00:00");
        assertThat(criada.get("saidaFinal").asText()).isEqualTo("17:00:00");
        assertThat(criada.get("ativa").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("a lista de um estabelecimento não traz as escalas de outro")
    void listaSoDoEstabelecimentoPedido() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long a = criarEstabelecimento().getId();
        long b = criarEstabelecimento().getId();
        criar(token, a, nomeNovo());

        assertThat(listar(token, a)).hasSize(1);
        assertThat(listar(token, b)).isEmpty();
    }

    @Test
    @DisplayName("funcionário e auditor não gravam; sem login nada passa")
    void soQuemGerenciaGrava() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        long id = criar(rh, estabelecimento, nomeNovo());
        for (Perfil perfil : new Perfil[] {Perfil.FUNCIONARIO, Perfil.AUDITOR}) {
            String token = entrar(criarUsuario(perfil));

            assertThat(
                            resposta(
                                            enviar(
                                                    token,
                                                    "/api/escalas",
                                                    corpo(estabelecimento, nomeNovo())))
                                    .getStatus())
                    .as("criar como " + perfil)
                    .isEqualTo(403);
            assertThat(
                            resposta(
                                            substituir(
                                                    token,
                                                    "/api/escalas/" + id,
                                                    corpo(estabelecimento, nomeNovo())))
                                    .getStatus())
                    .as("alterar como " + perfil)
                    .isEqualTo(403);
            assertThat(resposta(alterar(token, "/api/escalas/" + id + "/desativar")).getStatus())
                    .as("desativar como " + perfil)
                    .isEqualTo(403);
        }
        exigirNegado(consultar(null, "/api/escalas?estabelecimentoId=" + estabelecimento));
        exigirNegado(enviar(null, "/api/escalas", corpo(estabelecimento, nomeNovo())));
    }

    @Test
    @DisplayName("funcionário lê só as escalas do próprio estabelecimento; auditor lê as de todos")
    void leituraPorObjeto() throws Exception {
        String rh = entrar(criarUsuario(Perfil.RH));
        Estabelecimento meu = criarEstabelecimento();
        long outro = criarEstabelecimento().getId();
        criar(rh, meu.getId(), nomeNovo());
        criar(rh, outro, nomeNovo());
        String funcionario = entrar(criarUsuario(Perfil.FUNCIONARIO, meu));
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        assertThat(listar(funcionario, meu.getId())).hasSize(1);
        assertThat(
                        resposta(consultar(funcionario, "/api/escalas?estabelecimentoId=" + outro))
                                .getStatus())
                .isEqualTo(403);
        assertThat(listar(auditor, meu.getId())).hasSize(1);
        assertThat(listar(auditor, outro)).hasSize(1);
    }

    @Test
    @DisplayName("sem estabelecimento ou com um que não existe, a lista e o cadastro dão 400")
    void estabelecimentoObrigatorioEExistente() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));

        assertThat(resposta(consultar(token, "/api/escalas")).getStatus()).isEqualTo(400);
        assertThat(
                        resposta(consultar(token, "/api/escalas?estabelecimentoId=999999999"))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(enviar(token, "/api/escalas", corpo(999999999L, nomeNovo())))
                                .getStatus())
                .isEqualTo(400);
        String semEstabelecimento =
                ("{\"nome\":\"%s\",\"entrada\":\"08:00\",\"saidaIntervalo\":\"12:00\","
                                + "\"retornoIntervalo\":\"13:00\",\"saidaFinal\":\"17:00\"}")
                        .formatted(nomeNovo());
        assertThat(resposta(enviar(token, "/api/escalas", semEstabelecimento)).getStatus())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("estabelecimento inativo não ganha escala nova")
    void estabelecimentoInativoRecusado() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        Estabelecimento inativo = criarEstabelecimento();
        inativo.setAtivo(false);
        estabelecimentos.save(inativo);

        MockHttpServletResponse r =
                resposta(enviar(token, "/api/escalas", corpo(inativo.getId(), nomeNovo())));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString()).contains("Estabelecimento inativo.");
    }

    @Test
    @DisplayName("nome repetido no mesmo estabelecimento é recusado, ignorando maiúsculas")
    void nomeRepetidoRecusado() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String nome = nomeNovo();
        criar(token, estabelecimento, nome);

        MockHttpServletResponse r =
                resposta(enviar(token, "/api/escalas", corpo(estabelecimento, nome.toUpperCase())));

        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString()).contains(MENSAGEM_NOME_REPETIDO);
    }

    @Test
    @DisplayName("o mesmo nome pode existir em estabelecimentos diferentes")
    void mesmoNomeEmOutroEstabelecimento() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        String nome = nomeNovo();

        long a = criar(token, criarEstabelecimento().getId(), nome);
        long b = criar(token, criarEstabelecimento().getId(), nome);

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    @DisplayName("o nome de uma escala desativada pode ser usado de novo")
    void nomeLiberadoAposDesativar() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String nome = nomeNovo();
        long id = criar(token, estabelecimento, nome);

        assertThat(resposta(alterar(token, "/api/escalas/" + id + "/desativar")).getStatus())
                .isEqualTo(204);

        assertThat(criar(token, estabelecimento, nome)).isNotEqualTo(id);
    }

    @Test
    @DisplayName(
            "alterar para o nome de outra escala ativa é recusado; manter o próprio nome passa")
    void alterarComNomeDeOutra() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String nomeA = nomeNovo();
        long a = criar(token, estabelecimento, nomeA);
        String nomeB = nomeNovo();
        criar(token, estabelecimento, nomeB);

        assertThat(
                        resposta(
                                        substituir(
                                                token,
                                                "/api/escalas/" + a,
                                                corpo(estabelecimento, nomeB)))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(
                                        substituir(
                                                token,
                                                "/api/escalas/" + a,
                                                corpo(estabelecimento, nomeA)))
                                .getStatus())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("a escala não muda de estabelecimento: o do corpo da alteração é ignorado")
    void estabelecimentoNaoMuda() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long origem = criarEstabelecimento().getId();
        long destino = criarEstabelecimento().getId();
        String nome = nomeNovo();
        long id = criar(token, origem, nome);

        MockHttpServletResponse r =
                resposta(substituir(token, "/api/escalas/" + id, corpo(destino, nome + " b")));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(r.getContentAsString()).get("estabelecimentoId").asLong())
                .isEqualTo(origem);
        assertThat(listar(token, destino)).isEmpty();
        assertThat(listar(token, origem)).hasSize(1);
    }

    @Test
    @DisplayName("escala desativada ou inexistente não se altera nem se desativa de novo")
    void escalaForaDeUsoNaoSeMexe() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        long id = criar(token, estabelecimento, nomeNovo());
        assertThat(resposta(alterar(token, "/api/escalas/" + id + "/desativar")).getStatus())
                .isEqualTo(204);

        assertThat(resposta(alterar(token, "/api/escalas/" + id + "/desativar")).getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(
                                        substituir(
                                                token,
                                                "/api/escalas/" + id,
                                                corpo(estabelecimento, nomeNovo())))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(
                                        substituir(
                                                token,
                                                "/api/escalas/999999999",
                                                corpo(estabelecimento, nomeNovo())))
                                .getStatus())
                .isEqualTo(400);
    }

    @Test
    @DisplayName("horário fora de ordem, igual ou faltando é recusado, e nada fica gravado")
    void horariosInvalidos() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String[][] invalidos = {
            {"08:00", "13:00", "12:00", "17:00"},
            {"08:00", "12:00", "12:00", "17:00"},
            {"17:00", "12:00", "13:00", "08:00"},
        };
        for (String[] h : invalidos) {
            String nome = nomeNovo();
            String json = TrilhaDasEscalasTest.corpo(estabelecimento, nome, h[0], h[1], h[2], h[3]);

            assertThat(resposta(enviar(token, "/api/escalas", json)).getStatus())
                    .as(String.join(" ", h))
                    .isEqualTo(400);
            assertThat(totalComNome(nome)).isZero();
        }
        String semSaida =
                ("{\"estabelecimentoId\":%d,\"nome\":\"%s\",\"entrada\":\"08:00\","
                                + "\"saidaIntervalo\":\"12:00\",\"retornoIntervalo\":\"13:00\"}")
                        .formatted(estabelecimento, nomeNovo());
        assertThat(resposta(enviar(token, "/api/escalas", semSaida)).getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("nome vazio ou acima de 80 caracteres é recusado; com 80 passa")
    void nomeComTamanhoInvalido() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();

        assertThat(
                        resposta(enviar(token, "/api/escalas", corpo(estabelecimento, "   ")))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(
                                        enviar(
                                                token,
                                                "/api/escalas",
                                                corpo(estabelecimento, "x".repeat(81))))
                                .getStatus())
                .isEqualTo(400);
        assertThat(
                        resposta(
                                        enviar(
                                                token,
                                                "/api/escalas",
                                                corpo(estabelecimento, nomeComOitentaCaracteres())))
                                .getStatus())
                .isEqualTo(200);
    }

    @Test
    @DisplayName("alterar uma escala de nome com 80 caracteres para outro de 80 cabe na trilha")
    void alteracaoComNomesNoLimiteCabeNaTrilha() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        long id = criar(token, estabelecimento, nomeComOitentaCaracteres());

        MockHttpServletResponse r =
                resposta(
                        substituir(
                                token,
                                "/api/escalas/" + id,
                                TrilhaDasEscalasTest.corpo(
                                        estabelecimento,
                                        nomeComOitentaCaracteres(),
                                        "07:30",
                                        "11:30",
                                        "12:30",
                                        "16:30")));

        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        assertThat(
                        new JdbcTemplate(fonte)
                                .queryForObject(
                                        "SELECT count(*) FROM evento_arp WHERE tipo ="
                                                + " 'ESCALA_ATUALIZADA' AND detalhe LIKE ?",
                                        Long.class,
                                        "escala=" + id + ";%"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("id e ativa vindos no corpo são ignorados: quem manda é o servidor")
    void camposDoServidorNaoVemDoCorpo() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String nome = nomeNovo();
        String comIntruso =
                ("{\"id\":1,\"ativa\":false,\"estabelecimentoId\":%d,\"nome\":\"%s\","
                                + "\"entrada\":\"08:00\",\"saidaIntervalo\":\"12:00\","
                                + "\"retornoIntervalo\":\"13:00\",\"saidaFinal\":\"17:00\"}")
                        .formatted(estabelecimento, nome);

        MockHttpServletResponse criada = resposta(enviar(token, "/api/escalas", comIntruso));

        assertThat(criada.getStatus()).isEqualTo(200);
        JsonNode corpo = JSON.readTree(criada.getContentAsString());
        assertThat(corpo.get("id").asLong()).isNotEqualTo(1L);
        assertThat(corpo.get("ativa").asBoolean()).isTrue();
        long id = corpo.get("id").asLong();
        assertThat(
                        resposta(
                                        substituir(
                                                token,
                                                "/api/escalas/" + id,
                                                comIntruso.replace(nome, nome + " b")))
                                .getStatus())
                .isEqualTo(200);
        assertThat(ativa(id)).isTrue();
    }

    @Test
    @DisplayName("segundos são descartados: a escala guarda minutos cheios")
    void horariosEmMinutosCheios() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();

        MockHttpServletResponse r =
                resposta(
                        enviar(
                                token,
                                "/api/escalas",
                                TrilhaDasEscalasTest.corpo(
                                        estabelecimento,
                                        nomeNovo(),
                                        "08:00:30",
                                        "12:00:59",
                                        "13:00",
                                        "17:00")));

        assertThat(r.getStatus()).isEqualTo(200);
        JsonNode corpo = JSON.readTree(r.getContentAsString());
        assertThat(corpo.get("entrada").asText()).isEqualTo("08:00:00");
        assertThat(corpo.get("saidaIntervalo").asText()).isEqualTo("12:00:00");
        String colidem =
                TrilhaDasEscalasTest.corpo(
                        estabelecimento, nomeNovo(), "08:00:10", "08:00:50", "13:00", "17:00");
        assertThat(resposta(enviar(token, "/api/escalas", colidem)).getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("nome com quebra de linha é recusado; com ponto e vírgula é gravado como veio")
    void nomeSemCaractereDeControle() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        String comPontoEVirgula = "Turno; depois=x " + SEQUENCIA.incrementAndGet();

        assertThat(
                        resposta(
                                        enviar(
                                                token,
                                                "/api/escalas",
                                                corpo(estabelecimento, "linha1\\nlinha2")))
                                .getStatus())
                .isEqualTo(400);
        MockHttpServletResponse r =
                resposta(enviar(token, "/api/escalas", corpo(estabelecimento, comPontoEVirgula)));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(r.getContentAsString()).get("nome").asText())
                .isEqualTo(comPontoEVirgula);
    }

    @Test
    @DisplayName(
            "o teto vale por estabelecimento: cheio recusa, outro segue livre, desativar libera")
    void tetoDeEscalasAtivasPorEstabelecimento() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long cheio = criarEstabelecimento().getId();
        long livre = criarEstabelecimento().getId();
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        try {
            for (int i = 0; i < EscalaServico.LIMITE_DE_ESCALAS_ATIVAS; i++) {
                jdbc.update(
                        "INSERT INTO escala (estabelecimento_id, nome, entrada, saida_intervalo,"
                                + " retorno_intervalo, saida_final)"
                                + " VALUES (?, ?, '08:00', '12:00', '13:00', '17:00')",
                        cheio,
                        "Teto " + i);
            }

            MockHttpServletResponse recusada =
                    resposta(enviar(token, "/api/escalas", corpo(cheio, nomeNovo())));

            assertThat(recusada.getStatus()).isEqualTo(400);
            assertThat(recusada.getContentAsString()).contains("Limite de 200 escalas ativas");
            assertThat(
                            resposta(enviar(token, "/api/escalas", corpo(livre, nomeNovo())))
                                    .getStatus())
                    .isEqualTo(200);
            Long umaDoTeto =
                    jdbc.queryForObject(
                            "SELECT min(id) FROM escala WHERE estabelecimento_id = ?",
                            Long.class,
                            cheio);
            assertThat(
                            resposta(alterar(token, "/api/escalas/" + umaDoTeto + "/desativar"))
                                    .getStatus())
                    .isEqualTo(204);
            assertThat(
                            resposta(enviar(token, "/api/escalas", corpo(cheio, nomeNovo())))
                                    .getStatus())
                    .isEqualTo(200);
        } finally {
            jdbc.update("DELETE FROM escala WHERE estabelecimento_id IN (?, ?)", cheio, livre);
        }
    }

    @Test
    @DisplayName("o banco também barra horário fora de ordem, sem depender do serviço")
    void bancoBarraHorarioForaDeOrdem() {
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        long estabelecimento = criarEstabelecimento().getId();

        assertThatThrownBy(() ->
                        jdbc.update(
                                "INSERT INTO escala (estabelecimento_id, nome, entrada,"
                                        + " saida_intervalo, retorno_intervalo, saida_final)"
                                        + " VALUES (?, ?, '17:00', '12:00', '13:00', '08:00')",
                                estabelecimento,
                                nomeNovo()))
                .hasMessageContaining("ck_escala_horarios_em_ordem");
    }

    private static String nomeComOitentaCaracteres() {
        String base = "Longa " + SEQUENCIA.incrementAndGet() + "-";
        return base + "x".repeat(80 - base.length());
    }

    private boolean ativa(long id) {
        return Boolean.TRUE.equals(
                new JdbcTemplate(fonte)
                        .queryForObject(
                                "SELECT ativa FROM escala WHERE id = ?", Boolean.class, id));
    }

    private long totalComNome(String nome) {
        return new JdbcTemplate(fonte)
                .queryForObject("SELECT count(*) FROM escala WHERE nome = ?", Long.class, nome);
    }
}
