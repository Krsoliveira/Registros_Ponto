package com.app.registro_ponto.dominio;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Quanto se espera de trabalho num período, dia a dia, pela jornada vigente naquele dia. É a regra
 * única do "esperado" (banco de horas, resumo e painel). Com padrão em ciclo (ADR-0013), vale o dia
 * do ciclo; sem ele, a carga semanal dividida por cinco, de segunda a sexta, menos os feriados: sem
 * feriado e sem troca de carga, a semana dá exatamente a carga semanal.
 */
public final class CalculoDaJornada {

    /** Dias de trabalho por semana na conta do esperado (segunda a sexta). */
    public static final int DIAS_DE_TRABALHO_POR_SEMANA = 5;

    /** "Desde sempre": a vigência inicial de cada funcionário, para o passado ficar como era. */
    public static final LocalDate DESDE_SEMPRE = LocalDate.of(1900, 1, 1);

    private static final double MINUTOS_POR_HORA = 60.0;

    /**
     * Uma jornada que vale a partir de uma data (até a próxima vigência). Sem padrão, só a carga
     * semanal.
     */
    public record Vigencia(LocalDate desde, BigDecimal cargaSemanal, PadraoDeJornada padrao) {

        public Vigencia(LocalDate desde, BigDecimal cargaSemanal) {
            this(desde, cargaSemanal, null);
        }
    }

    private CalculoDaJornada() {}

    /** Horas esperadas de {@code inicio} a {@code fim}, as duas datas inclusive. */
    public static double horasEsperadas(
            List<Vigencia> vigencias, LocalDate inicio, LocalDate fim, DiasDoFuncionario dias) {
        double total = 0;
        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            total += horasNoDia(vigencias, dia, dias);
        }
        return Math.round(total * 100.0) / 100.0;
    }

    /** Horas esperadas num dia; zero antes do primeiro dia de trabalho e antes das vigências. */
    public static double horasNoDia(
            List<Vigencia> vigencias, LocalDate dia, DiasDoFuncionario dias) {
        if (dia.isBefore(dias.primeiroDia()) || dias.emFerias().test(dia)) {
            return 0;
        }
        return vigenciaEm(vigencias, dia)
                .map(vigencia -> horasDaVigencia(vigencia, dia, dias))
                .orElse(0.0);
    }

    private static double horasDaVigencia(
            Vigencia vigencia, LocalDate dia, DiasDoFuncionario dias) {
        PadraoDeJornada padrao = vigencia.padrao();
        if (padrao == null) {
            return ehFimDeSemana(dia) || dias.ehFeriado().test(dia)
                    ? 0
                    : vigencia.cargaSemanal().doubleValue() / DIAS_DE_TRABALHO_POR_SEMANA;
        }
        return padrao.feriadoAbate() && dias.ehFeriado().test(dia)
                ? 0
                : padrao.minutosEm(dia) / MINUTOS_POR_HORA;
    }

    private static boolean ehFimDeSemana(LocalDate dia) {
        DayOfWeek semana = dia.getDayOfWeek();
        return semana == DayOfWeek.SATURDAY || semana == DayOfWeek.SUNDAY;
    }

    /** A vigência que vale no dia: a mais recente que já começou. */
    public static Optional<Vigencia> vigenciaEm(List<Vigencia> vigencias, LocalDate dia) {
        return vigencias.stream()
                .filter(v -> !v.desde().isAfter(dia))
                .max(Comparator.comparing(Vigencia::desde));
    }

    /** A carga como número limpo para a resposta da API: 44.00 vira 44 e 42.50 vira 42.5. */
    public static BigDecimal paraResposta(BigDecimal carga) {
        if (carga == null) {
            return null;
        }
        BigDecimal limpa = carga.stripTrailingZeros();
        return limpa.scale() < 0 ? limpa.setScale(0) : limpa;
    }

    /** A carga vigente no dia (zero se nenhuma vigência começou até lá). */
    public static BigDecimal cargaEm(List<Vigencia> vigencias, LocalDate dia) {
        return vigenciaEm(vigencias, dia).map(Vigencia::cargaSemanal).orElse(BigDecimal.ZERO);
    }
}
