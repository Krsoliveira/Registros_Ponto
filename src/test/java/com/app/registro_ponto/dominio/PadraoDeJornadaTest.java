package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Jornada em ciclo (#149, spec 2026-12-padrao-de-jornada). */
class PadraoDeJornadaTest {

    /** Segunda-feira, 2 de novembro de 2026. */
    private static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 2);

    private static final LocalDate DOMINGO = SEGUNDA.plusDays(6);
    private static final DiasDoFuncionario SEM_FERIADO =
            new DiasDoFuncionario(CalculoDaJornada.DESDE_SEMPRE, d -> false);
    private static final List<Integer> SABADO_DE_4H = List.of(480, 480, 480, 480, 480, 240, 0);
    private static final List<Integer> DOZE_POR_TRINTA_E_SEIS = List.of(660, 0);

    private static List<Vigencia> comPadrao(List<Integer> ciclo, boolean feriadoAbate) {
        return List.of(
                new Vigencia(
                        CalculoDaJornada.DESDE_SEMPRE,
                        BigDecimal.valueOf(44),
                        new PadraoDeJornada(ciclo, SEGUNDA, feriadoAbate)));
    }

    private static double esperado(
            List<Vigencia> vigencias, LocalDate inicio, LocalDate fim, DiasDoFuncionario dias) {
        return CalculoDaJornada.horasEsperadas(vigencias, inicio, fim, dias);
    }

    private static DiasDoFuncionario feriadoEm(LocalDate data) {
        return new DiasDoFuncionario(CalculoDaJornada.DESDE_SEMPRE, data::equals);
    }

    @Test
    @DisplayName("CA-01: sem padrão, dois anos com feriados dão o mesmo que carga/5 de seg. a sex.")
    void semPadraoNadaMuda() {
        LocalDate inicio = LocalDate.of(2026, 1, 1);
        LocalDate fim = LocalDate.of(2027, 12, 31);
        DiasDoFuncionario dias =
                new DiasDoFuncionario(CalculoDaJornada.DESDE_SEMPRE, d -> d.getDayOfMonth() == 7);
        List<Vigencia> vigencias =
                List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, new BigDecimal("37.75")));

        double regraAnterior = 0;
        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            boolean util =
                    dia.getDayOfWeek() != DayOfWeek.SATURDAY
                            && dia.getDayOfWeek() != DayOfWeek.SUNDAY
                            && dia.getDayOfMonth() != 7;
            regraAnterior += util ? 37.75 / 5 : 0;
        }

        assertThat(esperado(vigencias, inicio, fim, dias))
                .isEqualTo(Math.round(regraAnterior * 100.0) / 100.0);
    }

    @Test
    @DisplayName("CA-02: sábado de 4 h dá 44 h na semana e nada no domingo")
    void sabadoDeQuatroHoras() {
        List<Vigencia> vigencias = comPadrao(SABADO_DE_4H, true);

        assertThat(esperado(vigencias, SEGUNDA, DOMINGO, SEM_FERIADO)).isEqualTo(44.0);
        assertThat(esperado(vigencias, SEGUNDA.plusDays(5), SEGUNDA.plusDays(5), SEM_FERIADO))
                .isEqualTo(4.0);
        assertThat(esperado(vigencias, DOMINGO, DOMINGO, SEM_FERIADO)).isZero();
    }

    @Test
    @DisplayName("CA-03: o 12x36 alterna através do mês, do ano e antes da referência")
    void cicloDeDoisDias() {
        PadraoDeJornada padrao =
                new PadraoDeJornada(DOZE_POR_TRINTA_E_SEIS, LocalDate.of(2026, 12, 31), false);

        assertThat(padrao.minutosEm(LocalDate.of(2026, 12, 31))).isEqualTo(660);
        assertThat(padrao.minutosEm(LocalDate.of(2027, 1, 1))).isZero();
        assertThat(padrao.minutosEm(LocalDate.of(2027, 1, 2))).isEqualTo(660);
        assertThat(padrao.minutosEm(LocalDate.of(2026, 12, 30))).isZero();
        assertThat(padrao.minutosEm(LocalDate.of(2026, 11, 30))).isZero();
        assertThat(padrao.minutosEm(LocalDate.of(2026, 11, 29))).isEqualTo(660);
    }

    @Test
    @DisplayName("CA-04: feriado zera o dia com \"abate\" ligado e não muda com ele desligado")
    void feriadoNoCiclo() {
        DiasDoFuncionario dias = feriadoEm(SEGUNDA);

        assertThat(esperado(comPadrao(SABADO_DE_4H, true), SEGUNDA, SEGUNDA, dias)).isZero();
        assertThat(esperado(comPadrao(DOZE_POR_TRINTA_E_SEIS, false), SEGUNDA, SEGUNDA, dias))
                .isEqualTo(11.0);
    }

    @Test
    @DisplayName("CA-05: padrão que começa na quinta não muda segunda a quarta")
    void padraoNoMeioDaSemana() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(40)),
                        new Vigencia(
                                SEGUNDA.plusDays(3),
                                BigDecimal.valueOf(44),
                                new PadraoDeJornada(SABADO_DE_4H, SEGUNDA, true)));

        // seg. a qua. 3 x 8 h; qui. e sex. 2 x 8 h; sábado 4 h
        assertThat(esperado(vigencias, SEGUNDA, DOMINGO, SEM_FERIADO)).isEqualTo(44.0);
        assertThat(esperado(vigencias, SEGUNDA, SEGUNDA.plusDays(2), SEM_FERIADO)).isEqualTo(24.0);
    }

    @Test
    @DisplayName("antes do primeiro dia de trabalho o ciclo não gera esperado")
    void antesDoPrimeiroDia() {
        DiasDoFuncionario dias = new DiasDoFuncionario(SEGUNDA.plusDays(4), d -> false);

        assertThat(esperado(comPadrao(SABADO_DE_4H, true), SEGUNDA, DOMINGO, dias)).isEqualTo(12.0);
    }

    @Test
    @DisplayName("CA-06: ciclo fora dos limites é recusado")
    void cicloInvalido() {
        for (List<Integer> ciclo :
                Arrays.asList(
                        List.of(480),
                        Collections.nCopies(29, 480),
                        List.of(480, -1),
                        List.of(480, 1441),
                        List.of(0, 0),
                        Arrays.asList(480, null))) {
            assertThatThrownBy(() -> new PadraoDeJornada(ciclo, SEGUNDA, true))
                    .as(String.valueOf(ciclo))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new PadraoDeJornada(SABADO_DE_4H, null, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("o padrão guarda uma cópia dos minutos")
    void minutosImutaveis() {
        List<Integer> origem = new ArrayList<>(DOZE_POR_TRINTA_E_SEIS);
        PadraoDeJornada padrao = new PadraoDeJornada(origem, SEGUNDA, false);

        origem.set(0, 0);

        assertThat(padrao.minutosEm(SEGUNDA)).isEqualTo(660);
    }
}
