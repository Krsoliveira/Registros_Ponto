package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Dois RHs na mesma escala: o nome repetido é erro de negócio (400) mesmo na corrida, e as edições
 * simultâneas se enfileiram, de modo que o "antes" da trilha é sempre o "depois" da anterior.
 */
class EscalaConcorrenciaTest extends IntegracaoBase {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int SIMULTANEAS = 6;
    private static final int RODADAS = 5;
    private static final int SEGUNDOS_DE_ESPERA = 60;

    @Autowired private DataSource fonte;

    @Test
    @DisplayName("criações simultâneas com o mesmo nome: uma passa, as outras dão 400, nenhuma 500")
    void mesmoNomeEmParalelo() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        ExecutorService pool = Executors.newFixedThreadPool(SIMULTANEAS);
        try {
            for (int rodada = 1; rodada <= RODADAS; rodada++) {
                String nome = "Corrida " + rodada + "-" + System.nanoTime();
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int i = 0; i < SIMULTANEAS; i++) {
                    respostas.add(
                            pool.submit(() -> {
                                largada.await();
                                return status(
                                        enviar(
                                                token,
                                                "/api/escalas",
                                                TrilhaDasEscalasTest.corpo(
                                                        estabelecimento,
                                                        nome,
                                                        "08:00",
                                                        "12:00",
                                                        "13:00",
                                                        "17:00")));
                            }));
                }
                largada.countDown();
                List<Integer> codigos = new ArrayList<>();
                for (Future<Integer> r : respostas) {
                    codigos.add(r.get(SEGUNDOS_DE_ESPERA, TimeUnit.SECONDS));
                }

                assertThat(codigos).as("rodada %d", rodada).doesNotContain(500);
                assertThat(codigos.stream().filter(c -> c == 200).count())
                        .as("respostas 200 na rodada %d", rodada)
                        .isEqualTo(1);
                assertThat(
                                new JdbcTemplate(fonte)
                                        .queryForObject(
                                                "SELECT count(*) FROM escala WHERE estabelecimento_id = ? AND nome = ?"
                                                        + " AND ativa",
                                                Long.class,
                                                estabelecimento,
                                                nome))
                        .as("escalas gravadas na rodada %d", rodada)
                        .isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName(
            "edições simultâneas da mesma escala se enfileiram: o antes de cada evento é o depois do anterior")
    void edicoesEmParaleloEncadeiam() throws Exception {
        String token = entrar(criarUsuario(Perfil.RH));
        long estabelecimento = criarEstabelecimento().getId();
        long id =
                JSON.readTree(
                                enviar(
                                                token,
                                                "/api/escalas",
                                                TrilhaDasEscalasTest.corpo(
                                                        estabelecimento,
                                                        "Base " + System.nanoTime(),
                                                        "08:00",
                                                        "12:00",
                                                        "13:00",
                                                        "17:00"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id")
                        .asLong();
        ExecutorService pool = Executors.newFixedThreadPool(SIMULTANEAS);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<Integer>> respostas = new ArrayList<>();
            for (int i = 0; i < SIMULTANEAS; i++) {
                String nome = "Edicao " + i + "-" + System.nanoTime();
                String corpo =
                        TrilhaDasEscalasTest.corpo(
                                estabelecimento,
                                nome,
                                "08:00",
                                "12:00",
                                "13:00",
                                "%02d:00".formatted(14 + i));
                respostas.add(
                        pool.submit(() -> {
                            largada.await();
                            return status(substituir(token, "/api/escalas/" + id, corpo));
                        }));
            }
            largada.countDown();
            for (Future<Integer> r : respostas) {
                assertThat(r.get(SEGUNDOS_DE_ESPERA, TimeUnit.SECONDS)).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }

        List<Map<String, Object>> eventos =
                new JdbcTemplate(fonte)
                        .queryForList(
                                "SELECT tipo, detalhe FROM evento_arp WHERE detalhe LIKE ? ORDER BY id",
                                "escala=" + id + ";%");
        assertThat(eventos).hasSize(1 + SIMULTANEAS);
        String estadoAtual =
                estadoDaCriacao(eventos.get(0).get("detalhe").toString(), id, estabelecimento);
        for (Map<String, Object> evento : eventos.subList(1, eventos.size())) {
            String detalhe = evento.get("detalhe").toString();
            String prefixo = "escala=" + id + ";estabelecimento=" + estabelecimento + ";antes=";
            assertThat(detalhe).startsWith(prefixo);
            String antes = detalhe.substring(prefixo.length(), detalhe.indexOf(";depois="));
            String depois = detalhe.substring(detalhe.indexOf(";depois=") + ";depois=".length());
            assertThat(antes).as("antes do evento %s", detalhe).isEqualTo(estadoAtual);
            estadoAtual = depois;
        }
    }

    private static String estadoDaCriacao(String detalhe, long id, long estabelecimento) {
        return detalhe.substring(
                ("escala=" + id + ";estabelecimento=" + estabelecimento + ";").length());
    }

    private static int status(org.springframework.test.web.servlet.ResultActions acao)
            throws Exception {
        return acao.andReturn().getResponse().getStatus();
    }
}
