package com.app.registro_ponto.dominio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Jornada que se repete em ciclo (ADR-0013): os minutos esperados em cada dia, a partir da data de
 * referência, para frente e para trás. A semana é um ciclo de 7 dias; o 12x36, um ciclo de 2.
 */
public record PadraoDeJornada(
        List<Integer> minutosPorDia, LocalDate referencia, boolean feriadoAbate) {

    public static final int CICLO_MINIMO = 2;
    public static final int CICLO_MAXIMO = 28;
    private static final int MINUTOS_DE_UMA_HORA = 60;
    private static final int MINUTOS_DE_UM_DIA = 24 * MINUTOS_DE_UMA_HORA;
    private static final int DIAS_DA_SEMANA = 7;

    public PadraoDeJornada {
        if (minutosPorDia == null
                || minutosPorDia.size() < CICLO_MINIMO
                || minutosPorDia.size() > CICLO_MAXIMO) {
            throw new IllegalArgumentException(
                    "O ciclo da jornada tem de %d a %d dias."
                            .formatted(CICLO_MINIMO, CICLO_MAXIMO));
        }
        if (minutosPorDia.stream().anyMatch(m -> m == null || m < 0 || m > MINUTOS_DE_UM_DIA)) {
            throw new IllegalArgumentException(
                    "Cada dia do ciclo tem de 0 a %d minutos.".formatted(MINUTOS_DE_UM_DIA));
        }
        if (minutosPorDia.stream().allMatch(m -> m == 0)) {
            throw new IllegalArgumentException("O ciclo precisa ter ao menos um dia de trabalho.");
        }
        if (referencia == null) {
            throw new IllegalArgumentException("Informe a data de referência do ciclo.");
        }
        minutosPorDia = List.copyOf(minutosPorDia);
    }

    /** Média semanal do ciclo, em horas com duas casas: é a "carga semanal" de quem o tem. */
    public BigDecimal cargaSemanalMedia() {
        long minutos = minutosPorDia.stream().mapToLong(Integer::longValue).sum();
        return BigDecimal.valueOf(minutos * DIAS_DA_SEMANA)
                .divide(
                        BigDecimal.valueOf((long) minutosPorDia.size() * MINUTOS_DE_UMA_HORA),
                        2,
                        RoundingMode.HALF_UP);
    }

    public int minutosEm(LocalDate dia) {
        long desdeAReferencia = ChronoUnit.DAYS.between(referencia, dia);
        return minutosPorDia.get(Math.floorMod(desdeAReferencia, minutosPorDia.size()));
    }
}
