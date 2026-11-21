package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;

/** CA-04 da spec do registro imutável: o CPF identifica o trabalhador e é dado pessoal. */
@ExtendWith(OutputCaptureExtension.class)
class CadastroComCpfTest extends IntegracaoBase {

    private static final AtomicInteger SEQUENCIA = new AtomicInteger();

    private static String matriculaNova() {
        return "CPF" + SEQUENCIA.incrementAndGet();
    }

    private static String corpo(String matricula, String cpfNoJson) {
        String cpf = cpfNoJson == null ? "" : ",\"cpf\":\"" + cpfNoJson + "\"";
        return "{\"matricula\":\"%s\",\"nome\":\"Novo %s\",\"turno\":\"Comercial\",\"cargaHorariaSemanal\":40,\"senha\":\"Senha-nova-1\"%s}"
                .formatted(matricula, matricula, cpf);
    }

    private static int status(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getStatus();
    }

    private static String texto(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    private String tokenDoRh() throws Exception {
        return entrar(criarUsuario(Perfil.RH));
    }

    @Test
    @DisplayName("CA-04: cadastro sem CPF é recusado com 400 e nada é criado")
    void semCpf() throws Exception {
        String matricula = matriculaNova();

        ResultActions resposta = enviar(tokenDoRh(), "/api/funcionarios", corpo(matricula, null));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).isEqualTo("CPF é obrigatório.");
        assertThat(funcionarios.findByMatricula(matricula)).isEmpty();
    }

    @Test
    @DisplayName("CA-04: CPF inválido é recusado com 400 sem repetir o CPF na resposta")
    void cpfInvalido() throws Exception {
        String matricula = matriculaNova();

        ResultActions resposta =
                enviar(tokenDoRh(), "/api/funcionarios", corpo(matricula, "12345678900"));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).isEqualTo("CPF inválido.").doesNotContain("12345678900");
        assertThat(funcionarios.findByMatricula(matricula)).isEmpty();
    }

    @Test
    @DisplayName("CA-04: CPF repetido é recusado, com ou sem máscara")
    void cpfRepetido() throws Exception {
        String token = tokenDoRh();
        String cpf = CpfsDeTeste.proximo();
        String mascaraCompleta =
                cpf.substring(0, 3)
                        + "."
                        + cpf.substring(3, 6)
                        + "."
                        + cpf.substring(6, 9)
                        + "-"
                        + cpf.substring(9);
        assertThat(status(enviar(token, "/api/funcionarios", corpo(matriculaNova(), cpf))))
                .isEqualTo(200);

        ResultActions repetido =
                enviar(token, "/api/funcionarios", corpo(matriculaNova(), mascaraCompleta));

        assertThat(status(repetido)).isEqualTo(400);
        assertThat(texto(repetido)).isEqualTo("CPF já cadastrado.");
    }

    @Test
    @DisplayName("cadastro válido guarda só os dígitos e a resposta traz o CPF mascarado")
    void cadastroValido() throws Exception {
        String matricula = matriculaNova();
        String cpf = CpfsDeTeste.proximo();
        String comMascara =
                cpf.substring(0, 3)
                        + "."
                        + cpf.substring(3, 6)
                        + "."
                        + cpf.substring(6, 9)
                        + "-"
                        + cpf.substring(9);

        ResultActions resposta =
                enviar(tokenDoRh(), "/api/funcionarios", corpo(matricula, comMascara));

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(funcionarios.findByMatricula(matricula).orElseThrow().getCpf()).isEqualTo(cpf);
        assertThat(texto(resposta))
                .contains("\"cpfMascarado\":\"" + cpf.substring(0, 3) + ".***.***-")
                .doesNotContain(cpf)
                .doesNotContain(comMascara);
    }

    @Test
    @DisplayName("a listagem de funcionários mostra o CPF mascarado, nunca completo")
    void listagemMascarada() throws Exception {
        String token = tokenDoRh();
        String cpf = CpfsDeTeste.proximo();
        enviar(token, "/api/funcionarios", corpo(matriculaNova(), cpf));

        String lista = texto(consultar(token, "/api/funcionarios"));

        assertThat(lista).contains("cpfMascarado").doesNotContain(cpf);
    }

    @Test
    @DisplayName("funcionário comum não cadastra ninguém, mesmo com CPF válido")
    void funcionarioComumNaoCadastra() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        assertThat(
                        status(
                                enviar(
                                        token,
                                        "/api/funcionarios",
                                        corpo(matriculaNova(), CpfsDeTeste.proximo()))))
                .isEqualTo(403);
    }

    @Test
    @DisplayName("RH preenche o CPF de funcionário antigo, mas não consegue trocá-lo depois")
    void rhPreencheMasNaoTroca() throws Exception {
        Usuario antigo = criarUsuarioSemCpf(Perfil.FUNCIONARIO);
        assertThat(antigo.getFuncionario().getCpf()).isNull();
        String rh = tokenDoRh();
        String caminho = "/api/funcionarios/" + antigo.getFuncionario().getId();
        String cpf = CpfsDeTeste.proximo();

        assertThat(status(substituir(rh, caminho, "{\"cpf\":\"" + cpf + "\"}"))).isEqualTo(200);
        assertThat(funcionarios.findById(antigo.getFuncionario().getId()).orElseThrow().getCpf())
                .isEqualTo(cpf);

        int troca = status(substituir(rh, caminho, "{\"cpf\":\"" + CpfsDeTeste.proximo() + "\"}"));

        assertThat(troca).isEqualTo(403);
        assertThat(funcionarios.findById(antigo.getFuncionario().getId()).orElseThrow().getCpf())
                .isEqualTo(cpf);
    }

    @Test
    @DisplayName("administrador troca o CPF cadastrado")
    void adminTroca() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String caminho = "/api/funcionarios/" + alvo.getFuncionario().getId();
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        substituir(admin, caminho, "{\"cpf\":\"" + CpfsDeTeste.proximo() + "\"}");
        String novo = CpfsDeTeste.proximo();

        assertThat(status(substituir(admin, caminho, "{\"cpf\":\"" + novo + "\"}"))).isEqualTo(200);

        assertThat(funcionarios.findById(alvo.getFuncionario().getId()).orElseThrow().getCpf())
                .isEqualTo(novo);
    }

    @Test
    @DisplayName("CPF de outro funcionário é recusado na atualização")
    void cpfDeOutroNaAtualizacao() throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String cpfDoPrimeiro = CpfsDeTeste.proximo();
        enviar(admin, "/api/funcionarios", corpo(matriculaNova(), cpfDoPrimeiro));
        Usuario segundo = criarUsuario(Perfil.FUNCIONARIO);

        ResultActions resposta =
                substituir(
                        admin,
                        "/api/funcionarios/" + segundo.getFuncionario().getId(),
                        "{\"cpf\":\"" + cpfDoPrimeiro + "\"}");

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).isEqualTo("CPF já cadastrado.");
    }

    @Test
    @DisplayName("duas requisições simultâneas com o mesmo CPF cadastram só uma pessoa")
    void corridaPorCpfRepetido() throws Exception {
        String token = tokenDoRh();
        String cpf = CpfsDeTeste.proximo();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            Future<Integer> a =
                    pool.submit(() -> {
                        largada.await();
                        return status(
                                enviar(token, "/api/funcionarios", corpo(matriculaNova(), cpf)));
                    });
            Future<Integer> b =
                    pool.submit(() -> {
                        largada.await();
                        return status(
                                enviar(token, "/api/funcionarios", corpo(matriculaNova(), cpf)));
                    });
            largada.countDown();

            int aceitas = (a.get() == 200 ? 1 : 0) + (b.get() == 200 ? 1 : 0);
            int recusadas = (a.get() == 400 ? 1 : 0) + (b.get() == 400 ? 1 : 0);

            assertThat(aceitas).as("cadastros aceitos").isEqualTo(1);
            assertThat(recusadas).as("cadastros recusados com 400").isEqualTo(1);
            assertThat(funcionarios.findByCpf(cpf)).isPresent();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName(
            "LGPD: o CPF não aparece em nenhum log durante cadastro, erro, atualização e negação")
    void cpfNaoVaiParaOLog(CapturedOutput saida) throws Exception {
        String admin = entrar(criarUsuario(Perfil.ADMIN));
        String rh = tokenDoRh();
        String valido = CpfsDeTeste.proximo();
        String repetido = CpfsDeTeste.proximo();
        String invalido = "12345678900";

        enviar(admin, "/api/funcionarios", corpo(matriculaNova(), valido));
        enviar(admin, "/api/funcionarios", corpo(matriculaNova(), invalido));
        enviar(admin, "/api/funcionarios", corpo(matriculaNova(), valido));
        Funcionario alvo = funcionarios.findByCpf(valido).orElseThrow();
        substituir(rh, "/api/funcionarios/" + alvo.getId(), "{\"cpf\":\"" + repetido + "\"}");

        assertThat(saida.getOut()).doesNotContain(valido).doesNotContain(repetido);
        assertThat(saida.getOut()).doesNotContain(invalido);
    }
}
