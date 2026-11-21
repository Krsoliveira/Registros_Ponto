package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** NSR sem lacuna, hash encadeado, instantes com fuso e verificação da cadeia (T4a da spec). */
@ExtendWith(OutputCaptureExtension.class)
class RegistroComNsrEHashTest extends IntegracaoBase {

    private static final int RODADAS = 10;
    private static final Pattern INSTANTE_DA_MARCACAO =
            Pattern.compile("\"instanteMarcacao\":\"([^\"]+)\"");
    private static final Pattern INSTANTE_DA_GRAVACAO =
            Pattern.compile("\"instanteGravacao\":\"([^\"]+)\"");

    @Autowired private DataSource dataSource;
    @Autowired private ConexaoDoDono dono;
    @Autowired private RegistroPontoRepositorio registros;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    /**
     * Simula um atacante com acesso de dono ao banco: desliga o gatilho de imutabilidade só dentro
     * da transação, adultera e religa antes do commit. Prova que a verificação da cadeia pega o que
     * a imutabilidade deveria ter impedido (defesa em profundidade).
     */
    private void adulterar(String sql, Object... argumentos) {
        DataSource donoDoBanco = dono.dataSource();
        JdbcTemplate banco = new JdbcTemplate(donoDoBanco);
        new TransactionTemplate(new DataSourceTransactionManager(donoDoBanco))
                .executeWithoutResult(status -> {
                    banco.execute(
                            "ALTER TABLE registros_ponto DISABLE TRIGGER trg_registros_ponto_sem_alteracao");
                    banco.update(sql, argumentos);
                    banco.execute(
                            "ALTER TABLE registros_ponto ENABLE TRIGGER trg_registros_ponto_sem_alteracao");
                });
    }

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private String marcarEntrada(Usuario u) throws Exception {
        String token = entrar(u);
        assertThat(status(baterPonto(token, "ENTRADA"))).isEqualTo(200);
        return token;
    }

    /** Uma cadeia de n marcações no estabelecimento (cada funcionário marca uma entrada). */
    private List<Usuario> cadeiaDe(Estabelecimento est, int n) throws Exception {
        List<Usuario> feitos = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
            marcarEntrada(u);
            feitos.add(u);
        }
        return feitos;
    }

    private String verificar(Estabelecimento est) throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        return texto(
                consultar(
                        admin, "/api/estabelecimentos/" + est.getId() + "/verificacao-da-cadeia"));
    }

    @Test
    @DisplayName(
            "CA-01: duas marcações simultâneas recebem NSR consecutivos, sem lacuna nem repetição")
    void nsrConsecutivoComConcorrencia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 1; rodada <= RODADAS; rodada++) {
                String tokenA = entrar(criarUsuario(Perfil.FUNCIONARIO, est));
                String tokenB = entrar(criarUsuario(Perfil.FUNCIONARIO, est));
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (String token : List.of(tokenA, tokenB)) {
                    respostas.add(
                            pool.submit(() -> {
                                largada.await();
                                return status(baterPonto(token, "ENTRADA"));
                            }));
                }
                largada.countDown();
                for (Future<Integer> r : respostas) {
                    assertThat(r.get()).as("resposta na rodada %d", rodada).isEqualTo(200);
                }
            }
        } finally {
            pool.shutdownNow();
        }

        List<Long> nsrs =
                jdbc().queryForList(
                                "SELECT nsr FROM registros_ponto WHERE estabelecimento_id = ? ORDER BY nsr",
                                Long.class,
                                est.getId());
        List<Long> esperados = new ArrayList<>();
        for (long i = 1; i <= RODADAS * 2L; i++) {
            esperados.add(i);
        }
        assertThat(nsrs).as("NSRs gravados").isEqualTo(esperados);
        assertThat(estabelecimentos.findById(est.getId()).orElseThrow().getNsrAtual())
                .isEqualTo(RODADAS * 2L);
        assertThat(verificar(est))
                .contains("\"valida\":true")
                .contains("\"marcacoesVerificadas\":20");
    }

    @Test
    @DisplayName("CA-02: cada estabelecimento tem a sua sequência, começando em 1")
    void sequenciasIndependentes() throws Exception {
        Estabelecimento a = criarEstabelecimento();
        Estabelecimento b = criarEstabelecimento();

        cadeiaDe(a, 3);
        cadeiaDe(b, 2);
        cadeiaDe(a, 1);

        assertThat(
                        jdbc().queryForList(
                                        "SELECT nsr FROM registros_ponto WHERE estabelecimento_id = ? ORDER BY nsr",
                                        Long.class,
                                        a.getId()))
                .containsExactly(1L, 2L, 3L, 4L);
        assertThat(
                        jdbc().queryForList(
                                        "SELECT nsr FROM registros_ponto WHERE estabelecimento_id = ? ORDER BY nsr",
                                        Long.class,
                                        b.getId()))
                .containsExactly(1L, 2L);
        assertThat(verificar(a)).contains("\"valida\":true");
        assertThat(verificar(b)).contains("\"valida\":true");
    }

    @Test
    @DisplayName(
            "CA-03: a resposta traz o NSR e os dois instantes com o fuso, a gravação nunca antes da marcação")
    void instantesComFuso() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        String token = marcarEntrada(u);

        String lista = texto(consultar(token, "/api/ponto/registros"));

        assertThat(lista).contains("\"nsr\":1");
        Matcher marcacao = INSTANTE_DA_MARCACAO.matcher(lista);
        Matcher gravacao = INSTANTE_DA_GRAVACAO.matcher(lista);
        assertThat(marcacao.find()).isTrue();
        assertThat(gravacao.find()).isTrue();
        OffsetDateTime instanteMarcacao = OffsetDateTime.parse(marcacao.group(1));
        OffsetDateTime instanteGravacao = OffsetDateTime.parse(gravacao.group(1));
        assertThat(instanteMarcacao.getOffset()).isEqualTo(ZoneOffset.ofHours(-3));
        assertThat(instanteGravacao.getOffset()).isEqualTo(ZoneOffset.ofHours(-3));
        assertThat(instanteGravacao).isAfterOrEqualTo(instanteMarcacao);
    }

    @Test
    @DisplayName("a hora local gravada é o instante em UTC mais o fuso da própria marcação")
    void horaLocalEspelhaOInstante() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        marcarEntrada(u);

        RegistroPonto r =
                registros
                        .findByFuncionarioIdOrderByHoraMarcacaoDesc(u.getFuncionario().getId())
                        .get(0);

        ZoneOffset deslocamento = ZoneOffset.ofTotalSeconds(r.getFusoMinutos() * 60);
        assertThat(LocalDateTime.ofInstant(r.getInstanteMarcacao(), deslocamento))
                .isEqualTo(r.getHoraMarcacao());
        assertThat(r.getCpf()).isEqualTo(u.getFuncionario().getCpf());
        assertThat(r.getHash()).matches("[0-9a-f]{64}");
        assertThat(r.getVersaoHash()).isEqualTo((short) 1);
        assertThat(r.getOrigem()).isEqualTo(RegistroPonto.Origem.NOVA);
    }

    @Test
    @DisplayName("CA-05: uma cadeia íntegra é válida e conta as marcações")
    void cadeiaIntegra() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        assertThat(verificar(est))
                .contains("\"valida\":true")
                .contains("\"marcacoesVerificadas\":5")
                .contains("\"nsrDaDivergencia\":null");
    }

    @Test
    @DisplayName("CA-05: marcação alterada direto no banco é apontada pelo NSR")
    void marcacaoAlterada() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        adulterar(
                "UPDATE registros_ponto SET tipo_marcacao = 'SAIDA_FINAL' WHERE estabelecimento_id = ? AND nsr = 3",
                est.getId());

        assertThat(verificar(est))
                .contains("\"valida\":false")
                .contains("\"nsrDaDivergencia\":3")
                .contains("alterada")
                .contains("\"marcacoesVerificadas\":2");
    }

    @Test
    @DisplayName("CA-05: CPF alterado direto no banco também é apontado")
    void cpfAlterado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        adulterar(
                "UPDATE registros_ponto SET cpf = '11144477735' WHERE estabelecimento_id = ? AND nsr = 4",
                est.getId());

        assertThat(verificar(est)).contains("\"valida\":false").contains("\"nsrDaDivergencia\":4");
    }

    @Test
    @DisplayName("CA-05: marcação do meio removida direto no banco aparece como lacuna de NSR")
    void marcacaoRemovida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        adulterar(
                "DELETE FROM registros_ponto WHERE estabelecimento_id = ? AND nsr = 3",
                est.getId());

        assertThat(verificar(est))
                .contains("\"valida\":false")
                .contains("\"nsrDaDivergencia\":3")
                .contains("lacuna");
    }

    @Test
    @DisplayName(
            "CA-05: remover a última marcação, que não quebra nenhum elo seguinte, é detectado pelo contador")
    void ultimaMarcacaoRemovida() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        adulterar(
                "DELETE FROM registros_ponto WHERE estabelecimento_id = ? AND nsr = 5",
                est.getId());

        assertThat(verificar(est))
                .contains("\"valida\":false")
                .contains("\"nsrDaDivergencia\":5")
                .contains("contador");
    }

    @Test
    @DisplayName("CA-05: hash trocado por outro hash válido é detectado")
    void hashTrocado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 5);

        adulterar(
                "UPDATE registros_ponto SET hash = ? WHERE estabelecimento_id = ? AND nsr = 2",
                "b".repeat(64),
                est.getId());

        assertThat(verificar(est)).contains("\"valida\":false").contains("\"nsrDaDivergencia\":2");
    }

    @Test
    @DisplayName("CA-12: falha na gravação não confirma a marcação e não consome o NSR")
    void falhaNaGravacaoNaoConsomeONsr() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        cadeiaDe(est, 1);
        // Faz o próximo NSR colidir com o que já existe: a gravação falha dentro da transação
        jdbc().update("UPDATE estabelecimentos SET nsr_atual = 0 WHERE id = ?", est.getId());
        Usuario segundo = criarUsuario(Perfil.FUNCIONARIO, est);

        ResultActions resposta = baterPonto(entrar(segundo), "ENTRADA");

        assertThat(status(resposta)).isEqualTo(500);
        assertThat(texto(resposta)).doesNotContain("registrada");
        assertThat(
                        jdbc().queryForObject(
                                        "SELECT COUNT(*) FROM registros_ponto WHERE funcionario_id = ?",
                                        Integer.class,
                                        segundo.getFuncionario().getId()))
                .isZero();
        assertThat(
                        jdbc().queryForObject(
                                        "SELECT nsr_atual FROM estabelecimentos WHERE id = ?",
                                        Long.class,
                                        est.getId()))
                .isZero();

        jdbc().update("UPDATE estabelecimentos SET nsr_atual = 1 WHERE id = ?", est.getId());
        assertThat(status(baterPonto(entrar(segundo), "ENTRADA"))).isEqualTo(200);
        assertThat(verificar(est))
                .contains("\"valida\":true")
                .contains("\"marcacoesVerificadas\":2");
    }

    @Test
    @DisplayName("sem CPF não se marca ponto e a mensagem não traz dado pessoal")
    void semCpfNaApi() throws Exception {
        Usuario antigo = criarUsuarioSemCpf(Perfil.FUNCIONARIO);

        ResultActions resposta = baterPonto(entrar(antigo), "ENTRADA");

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).isEqualTo("Cadastro incompleto: o funcionário não tem CPF.");
    }

    @Test
    @DisplayName("com CPF mas sem estabelecimento não se marca ponto")
    void semEstabelecimentoNaApi() throws Exception {
        Usuario semLocal = criarUsuarioSemEstabelecimento(Perfil.FUNCIONARIO);

        ResultActions resposta = baterPonto(entrar(semLocal), "ENTRADA");

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).contains("estabelecimento ativo");
        assertThat(
                        registros.findByFuncionarioIdOrderByHoraMarcacaoDesc(
                                semLocal.getFuncionario().getId()))
                .isEmpty();
    }

    @Test
    @DisplayName("estabelecimento desativado não aceita marcação")
    void estabelecimentoDesativado() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        est.setAtivo(false);
        estabelecimentos.save(est);

        assertThat(status(baterPonto(entrar(u), "ENTRADA"))).isEqualTo(400);
    }

    @Test
    @DisplayName("marcação migrada, sem CPF, aparece na lista com NSR e instantes")
    void marcacaoMigradaNaLista() throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, criarEstabelecimento());
        RegistroPonto migrada =
                new RegistroPonto(
                        u.getFuncionario(),
                        LocalDateTime.of(2026, 1, 5, 8, 0),
                        RegistroPonto.TipoMarcacao.ENTRADA,
                        null,
                        null,
                        null);
        migrada.setEstabelecimento(u.getFuncionario().getEstabelecimento());
        migrada.setNsr(1L);
        migrada.setInstanteMarcacao(Instant.parse("2026-01-05T11:00:00Z"));
        migrada.setInstanteGravacao(Instant.parse("2026-01-05T11:00:00Z"));
        migrada.setFusoMinutos((short) -180);
        migrada.setHashAnterior("0".repeat(64));
        migrada.setHash("a".repeat(64));
        migrada.setVersaoHash((short) 1);
        migrada.setOrigem(RegistroPonto.Origem.MIGRADA);
        registros.save(migrada);

        String lista = texto(consultar(entrar(u), "/api/ponto/registros"));

        assertThat(lista).contains("\"nsr\":1").doesNotContain("\"nsr\":null");
    }

    @Test
    @DisplayName("a verificação da cadeia é só do administrador")
    void verificacaoSoAdmin() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String caminho = "/api/estabelecimentos/" + est.getId() + "/verificacao-da-cadeia";

        assertThat(status(consultar(entrar(criarUsuario(Perfil.RH)), caminho))).isEqualTo(403);
        assertThat(status(consultar(entrar(criarUsuario(Perfil.FUNCIONARIO)), caminho)))
                .isEqualTo(403);
        assertThat(status(consultar(entrar(criarUsuario(Perfil.ADMIN)), caminho))).isEqualTo(200);
        exigirNegado(consultar(null, caminho));
    }

    @Test
    @DisplayName("verificar estabelecimento inexistente responde 400")
    void verificacaoDeInexistente() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));

        assertThat(status(consultar(admin, "/api/estabelecimentos/9999999/verificacao-da-cadeia")))
                .isEqualTo(400);
    }

    @Test
    @DisplayName(
            "marcações simultâneas em dois estabelecimentos não travam e as duas cadeias ficam válidas")
    void doisEstabelecimentosEmParalelo() throws Exception {
        Estabelecimento a = criarEstabelecimento();
        Estabelecimento b = criarEstabelecimento();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            tokens.add(entrar(criarUsuario(Perfil.FUNCIONARIO, a)));
            tokens.add(entrar(criarUsuario(Perfil.FUNCIONARIO, b)));
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<Integer>> respostas = new ArrayList<>();
            for (String token : tokens) {
                respostas.add(
                        pool.submit(() -> {
                            largada.await();
                            return status(baterPonto(token, "ENTRADA"));
                        }));
            }
            largada.countDown();
            for (Future<Integer> r : respostas) {
                assertThat(r.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(verificar(a)).contains("\"valida\":true").contains("\"marcacoesVerificadas\":4");
        assertThat(verificar(b)).contains("\"valida\":true").contains("\"marcacoesVerificadas\":4");
    }

    @Test
    @DisplayName("LGPD: o CPF não aparece em nenhum log ao marcar ponto")
    void cpfNaoVaiParaOLog(CapturedOutput saida) throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        Usuario semCpf = criarUsuarioSemCpf(Perfil.FUNCIONARIO);

        baterPonto(entrar(u), "ENTRADA");
        baterPonto(entrar(semCpf), "ENTRADA");

        assertThat(saida.getOut()).doesNotContain(u.getFuncionario().getCpf());
    }
}
