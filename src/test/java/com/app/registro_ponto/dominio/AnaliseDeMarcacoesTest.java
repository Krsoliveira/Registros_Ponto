package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.AnaliseDeMarcacoes.Marca;
import com.app.registro_ponto.dominio.AnaliseDeMarcacoes.Pendencia;
import com.app.registro_ponto.dominio.AnaliseDeMarcacoes.Tipo;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AnaliseDeMarcacoesTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 11, 23);
    private static final LocalDate ONTEM = HOJE.minusDays(1);

    private static Marca marca(LocalDate dia, String hora, TipoMarcacao tipo) {
        return new Marca(dia.atTime(LocalTime.parse(hora)), tipo);
    }

    private static List<Pendencia> analisar(Marca... marcas) {
        return AnaliseDeMarcacoes.pendenciasDosDiasFechados(List.of(marcas), HOJE);
    }

    @Test
    @DisplayName("dia completo, com intervalo, não tem pendência")
    void diaCompleto() {
        assertThat(
                        analisar(
                                marca(ONTEM, "08:00", TipoMarcacao.ENTRADA),
                                marca(ONTEM, "12:00", TipoMarcacao.SAIDA_INTERVALO),
                                marca(ONTEM, "13:00", TipoMarcacao.RETORNO_INTERVALO),
                                marca(ONTEM, "18:00", TipoMarcacao.SAIDA_FINAL)))
                .isEmpty();
    }

    @Test
    @DisplayName("entrada sem saída é pendência, com a hora da entrada")
    void entradaSemSaida() {
        List<Pendencia> pendencias = analisar(marca(ONTEM, "08:00", TipoMarcacao.ENTRADA));

        assertThat(pendencias)
                .containsExactly(
                        new Pendencia(
                                ONTEM,
                                Tipo.ENTRADA_SEM_SAIDA,
                                LocalTime.of(8, 0),
                                TipoMarcacao.ENTRADA));
    }

    @Test
    @DisplayName("saída sem entrada é pendência")
    void saidaSemEntrada() {
        assertThat(analisar(marca(ONTEM, "18:00", TipoMarcacao.SAIDA_FINAL)))
                .extracting(Pendencia::tipo)
                .containsExactly(Tipo.SAIDA_SEM_ENTRADA);
    }

    @Test
    @DisplayName("duas entradas seguidas: a primeira ficou sem saída")
    void duasEntradasSeguidas() {
        List<Pendencia> pendencias =
                analisar(
                        marca(ONTEM, "08:00", TipoMarcacao.ENTRADA),
                        marca(ONTEM, "13:00", TipoMarcacao.RETORNO_INTERVALO),
                        marca(ONTEM, "18:00", TipoMarcacao.SAIDA_FINAL));

        assertThat(pendencias)
                .containsExactly(
                        new Pendencia(
                                ONTEM,
                                Tipo.ENTRADA_SEM_SAIDA,
                                LocalTime.of(8, 0),
                                TipoMarcacao.ENTRADA));
    }

    @Test
    @DisplayName("retorno de intervalo sem a saída do intervalo conta como entrada sem saída")
    void retornoSemSaida() {
        assertThat(
                        analisar(
                                marca(ONTEM, "08:00", TipoMarcacao.ENTRADA),
                                marca(ONTEM, "12:00", TipoMarcacao.SAIDA_INTERVALO),
                                marca(ONTEM, "13:00", TipoMarcacao.RETORNO_INTERVALO)))
                .extracting(Pendencia::tipo, Pendencia::marcacao)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                Tipo.ENTRADA_SEM_SAIDA, TipoMarcacao.RETORNO_INTERVALO));
    }

    @Test
    @DisplayName("hoje fica de fora: o expediente pode estar em andamento")
    void hojeNaoConta() {
        assertThat(analisar(marca(HOJE, "08:00", TipoMarcacao.ENTRADA))).isEmpty();
    }

    @Test
    @DisplayName("vários dias saem em ordem de data, cada um com a sua pendência")
    void variosDias() {
        LocalDate anteontem = HOJE.minusDays(2);

        List<Pendencia> pendencias =
                analisar(
                        marca(ONTEM, "08:00", TipoMarcacao.ENTRADA),
                        marca(anteontem, "09:00", TipoMarcacao.ENTRADA),
                        marca(anteontem, "17:00", TipoMarcacao.SAIDA_FINAL));

        assertThat(pendencias).extracting(Pendencia::dia).containsExactly(ONTEM);
    }

    @Test
    @DisplayName("a ordem de chegada não importa: a análise ordena pela hora")
    void foraDeOrdem() {
        assertThat(
                        analisar(
                                marca(ONTEM, "18:00", TipoMarcacao.SAIDA_FINAL),
                                marca(ONTEM, "08:00", TipoMarcacao.ENTRADA)))
                .isEmpty();
    }

    @Test
    @DisplayName("sem marcações não há pendência")
    void vazio() {
        assertThat(AnaliseDeMarcacoes.pendenciasDosDiasFechados(List.of(), HOJE)).isEmpty();
    }

    @Test
    @DisplayName("o dia é o dia civil da marcação: virar a meia-noite separa os dias")
    void meiaNoite() {
        LocalDateTime entradaTarde = ONTEM.atTime(22, 0);
        LocalDateTime saidaManha = HOJE.atTime(6, 0);

        List<Pendencia> pendencias =
                AnaliseDeMarcacoes.pendenciasDosDiasFechados(
                        List.of(
                                new Marca(entradaTarde, TipoMarcacao.ENTRADA),
                                new Marca(saidaManha, TipoMarcacao.SAIDA_FINAL)),
                        HOJE.plusDays(1));

        // Não há turno que atravesse a meia-noite (limite das 23:30, #128): cada dia é analisado
        // sozinho.
        assertThat(pendencias)
                .extracting(Pendencia::tipo)
                .containsExactly(Tipo.ENTRADA_SEM_SAIDA, Tipo.SAIDA_SEM_ENTRADA);
    }

    private static List<Pendencia> doDiaEmCurso(Marca... marcas) {
        return AnaliseDeMarcacoes.incoerenciasDoDiaEmCurso(HOJE, List.of(marcas));
    }

    @Test
    @DisplayName("dia em curso: entrada ainda aberta não é incoerência")
    void diaEmCursoComEntradaAbertaEstaCoerente() {
        assertThat(doDiaEmCurso(marca(HOJE, "08:00", TipoMarcacao.ENTRADA))).isEmpty();
    }

    @Test
    @DisplayName("dia em curso: entrada, intervalo e retorno estão coerentes")
    void diaEmCursoComIntervaloEstaCoerente() {
        assertThat(
                        doDiaEmCurso(
                                marca(HOJE, "08:00", TipoMarcacao.ENTRADA),
                                marca(HOJE, "12:00", TipoMarcacao.SAIDA_INTERVALO),
                                marca(HOJE, "13:00", TipoMarcacao.RETORNO_INTERVALO)))
                .isEmpty();
    }

    @Test
    @DisplayName("dia em curso: entrada e saída estão coerentes")
    void diaEmCursoFechadoEstaCoerente() {
        assertThat(
                        doDiaEmCurso(
                                marca(HOJE, "08:00", TipoMarcacao.ENTRADA),
                                marca(HOJE, "17:00", TipoMarcacao.SAIDA_FINAL)))
                .isEmpty();
    }

    @Test
    @DisplayName("dia em curso: saída sem entrada é incoerência")
    void diaEmCursoComSaidaSemEntrada() {
        assertThat(doDiaEmCurso(marca(HOJE, "17:00", TipoMarcacao.SAIDA_FINAL)))
                .extracting(Pendencia::tipo)
                .containsExactly(Tipo.SAIDA_SEM_ENTRADA);
    }

    @Test
    @DisplayName("dia em curso: duas entradas seguidas são incoerência")
    void diaEmCursoComDuasEntradasSeguidas() {
        assertThat(
                        doDiaEmCurso(
                                marca(HOJE, "08:00", TipoMarcacao.ENTRADA),
                                marca(HOJE, "09:00", TipoMarcacao.ENTRADA)))
                .extracting(Pendencia::tipo)
                .containsExactly(Tipo.ENTRADA_SEM_SAIDA);
    }
}
