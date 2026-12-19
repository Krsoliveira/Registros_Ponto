package com.app.registro_ponto.dominio;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Quanto se espera de trabalho num período: em cada dia útil, a carga semanal vigente naquele dia
 * dividida pelos cinco dias da semana de trabalho. É a regra única do "esperado" (banco de horas,
 * resumo e painel). Sem feriado e sem troca de carga, uma semana de segunda a domingo dá exatamente
 * a carga semanal.
 */
public final class CalculoDaJornada {

    /** Dias de trabalho por semana na conta do esperado (segunda a sexta). */
    public static final int DIAS_DE_TRABALHO_POR_SEMANA = 5;

    /** "Desde sempre": a vigência inicial de cada funcionário, para o passado ficar como era. */
    public static final LocalDate DESDE_SEMPRE = LocalDate.of(1900, 1, 1);

    /** Uma carga semanal que vale a partir de uma data (até a próxima vigência). */
    public record Vigencia(LocalDate desde, BigDecimal cargaSemanal) {}

    private CalculoDaJornada() {}

    /** Horas esperadas de {@code inicio} a {@code fim}, as duas datas inclusive. */
    public static double horasEsperadas(
            List<Vigencia> vigencias,
            LocalDate inicio,
            LocalDate fim,
            Predicate<LocalDate> ehDiaUtil) {
        List<Vigencia> ordenadas =
                vigencias.stream().sorted(Comparator.comparing(Vigencia::desde)).toList();
        double total = 0;
        for (LocalDate dia = inicio; !dia.isAfter(fim); dia = dia.plusDays(1)) {
            if (ehDiaUtil.test(dia)) {
                total += cargaEm(ordenadas, dia).doubleValue() / DIAS_DE_TRABALHO_POR_SEMANA;
            }
        }
        return Math.round(total * 100.0) / 100.0;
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
        return vigencias.stream()
                .filter(v -> !v.desde().isAfter(dia))
                .max(Comparator.comparing(Vigencia::desde))
                .map(Vigencia::cargaSemanal)
                .orElse(BigDecimal.ZERO);
    }
}
