package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * CA-04 e CA-05 da spec do primeiro dia de trabalho ({@code
 * docs/specs/2026-12-inicio-de-jornada.md}): o servidor decide a data, no cadastro e na edição; a
 * tela nunca é a única barreira.
 */
class PrimeiroDiaDeTrabalhoApiTest extends IntegracaoBase {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final String TRECHO_DA_RECUSA = "data futura";
    private static final int DIAS_NO_FUTURO = 2;
    private static final int DIAS_NO_PASSADO = 10;
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();

    private static LocalDate hoje() {
        return LocalDate.now(SAO_PAULO);
    }

    private static String matriculaNova() {
        return "PD" + SEQUENCIA.incrementAndGet();
    }

    private static String corpoDoCadastro(String matricula, LocalDate primeiroDia) {
        String data =
                primeiroDia == null ? "" : ",\"primeiroDiaDeTrabalho\":\"" + primeiroDia + "\"";
        return ("{\"matricula\":\"%s\",\"nome\":\"Novo %s\",\"turno\":\"Comercial\","
                        + "\"cargaHorariaSemanal\":40,\"senha\":\"Senha-nova-1\",\"cpf\":\"%s\"%s}")
                .formatted(matricula, matricula, CpfsDeTeste.proximo(), data);
    }

    private static String corpoDaEdicao(LocalDate primeiroDia) {
        return "{\"primeiroDiaDeTrabalho\":\"" + primeiroDia + "\"}";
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

    private LocalDate primeiroDiaGravado(Long funcionarioId) {
        return funcionarios.findById(funcionarioId).orElseThrow().getPrimeiroDiaDeTrabalho();
    }

    @Test
    @DisplayName("CA-05: cadastro sem a data grava o primeiro dia de trabalho como hoje")
    void cadastroSemDataUsaHoje() throws Exception {
        String matricula = matriculaNova();
        LocalDate antes = hoje();

        ResultActions resposta =
                enviar(tokenDoRh(), "/api/funcionarios", corpoDoCadastro(matricula, null));

        LocalDate depois = hoje();
        assertThat(status(resposta)).isEqualTo(200);
        LocalDate gravado =
                funcionarios.findByMatricula(matricula).orElseThrow().getPrimeiroDiaDeTrabalho();
        assertThat(gravado).isBetween(antes, depois);
        assertThat(texto(resposta)).contains("\"primeiroDiaDeTrabalho\":\"" + gravado + "\"");
    }

    @Test
    @DisplayName("CA-05: cadastro com data passada guarda a data informada, sem trocá-la por hoje")
    void cadastroComDataPassadaGuardaAInformada() throws Exception {
        String matricula = matriculaNova();
        LocalDate informada = hoje().minusDays(DIAS_NO_PASSADO);

        ResultActions resposta =
                enviar(tokenDoRh(), "/api/funcionarios", corpoDoCadastro(matricula, informada));

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(funcionarios.findByMatricula(matricula).orElseThrow().getPrimeiroDiaDeTrabalho())
                .isEqualTo(informada);
    }

    @Test
    @DisplayName("CA-04: cadastro com data futura é recusado com 400 e nada é criado")
    void cadastroComDataFuturaERecusado() throws Exception {
        String matricula = matriculaNova();

        ResultActions resposta =
                enviar(
                        tokenDoRh(),
                        "/api/funcionarios",
                        corpoDoCadastro(matricula, hoje().plusDays(DIAS_NO_FUTURO)));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).contains(TRECHO_DA_RECUSA);
        assertThat(funcionarios.findByMatricula(matricula)).isEmpty();
    }

    @Test
    @DisplayName("CA-04: edição com data futura é recusada com 400 e o cadastro não muda")
    void edicaoComDataFuturaERecusadaENadaMuda() throws Exception {
        String token = tokenDoRh();
        Funcionario alvo = criarUsuario(Perfil.FUNCIONARIO).getFuncionario();
        LocalDate antes = primeiroDiaGravado(alvo.getId());

        ResultActions resposta =
                substituir(
                        token,
                        "/api/funcionarios/" + alvo.getId(),
                        corpoDaEdicao(hoje().plusDays(DIAS_NO_FUTURO)));

        assertThat(status(resposta)).isEqualTo(400);
        assertThat(texto(resposta)).contains(TRECHO_DA_RECUSA);
        assertThat(primeiroDiaGravado(alvo.getId())).isEqualTo(antes);
    }

    @Test
    @DisplayName("RN-05: edição com data passada corrige o primeiro dia de trabalho")
    void edicaoComDataPassadaCorrigeOPrimeiroDia() throws Exception {
        String token = tokenDoRh();
        Funcionario alvo = criarUsuario(Perfil.FUNCIONARIO).getFuncionario();
        LocalDate corrigida = hoje().minusDays(DIAS_NO_PASSADO);

        ResultActions resposta =
                substituir(token, "/api/funcionarios/" + alvo.getId(), corpoDaEdicao(corrigida));

        assertThat(status(resposta)).isEqualTo(200);
        assertThat(primeiroDiaGravado(alvo.getId())).isEqualTo(corrigida);
    }

    @Test
    @DisplayName("sem data a gravação falha, em vez de assumir o dia do fuso da máquina (#168)")
    void semDataNaoGravaComODiaDaMaquina() {
        Funcionario semData = new Funcionario("SEM-DATA-168", "Teste Sem Data", "Comercial", 40);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> funcionarios.saveAndFlush(semData))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("o resumo só espera horas a partir do primeiro dia: sem isso as extras sumiriam")
    void resumoNaoEsperaHorasAntesDoPrimeiroDia() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        LocalDate primeiroDia = diaUtilRecente();
        Funcionario f = u.getFuncionario();
        f.setPrimeiroDiaDeTrabalho(primeiroDia);
        funcionarios.save(f);
        int diasAtras = (int) java.time.temporal.ChronoUnit.DAYS.between(primeiroDia, hoje());
        semearMarcacaoEm(f, est, "ENTRADA", diasAtras, "08:00");
        semearMarcacaoEm(f, est, "SAIDA_FINAL", diasAtras, "18:00");

        String resumo =
                texto(
                        consultar(
                                entrar(u),
                                "/api/ponto/resumo?filtro=custom&dataInicio=%s&dataFim=%s"
                                        .formatted(primeiroDia.minusDays(7), primeiroDia)));

        // 10 h trabalhadas contra 8 h esperadas (só o primeiro dia): 2 h extras. Com o esperado
        // da semana inteira, as extras seriam 0.
        assertThat(resumo).contains("\"totalHoras\":10.0").contains("\"horasExtras\":2.0");
    }

    /** Um dia útil no passado recente que não é feriado nacional (o teste usa o relógio real). */
    private static LocalDate diaUtilRecente() {
        LocalDate dia = hoje().minusDays(3);
        while (dia.getDayOfWeek() == DayOfWeek.SATURDAY
                || dia.getDayOfWeek() == DayOfWeek.SUNDAY
                || ehFeriadoNacional(dia)) {
            dia = dia.minusDays(1);
        }
        return dia;
    }

    private static boolean ehFeriadoNacional(LocalDate dia) {
        return CalendarioNacional.doAno(dia.getYear()).stream()
                .anyMatch(d -> d.data().equals(dia) && d.tipo() == CalendarioNacional.Tipo.FERIADO);
    }
}
