package com.app.registro_ponto.dto;

import com.app.registro_ponto.dominio.PadraoDeJornada;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** O padrão de jornada em ciclo, na entrada e na resposta da API (ADR-0013). */
public record PadraoDeJornadaDTO(
        // BigDecimal e não Integer: o desserializador cortaria 480.5 para 480 sem avisar.
        List<BigDecimal> minutosPorDia, LocalDate referencia, Boolean feriadoAbate) {

    /** Valida pelo domínio; "feriado abate" não tem valor presumido. */
    public PadraoDeJornada paraDominio() {
        if (feriadoAbate == null) {
            throw new IllegalArgumentException("Informe se o feriado abate o esperado.");
        }
        List<Integer> minutos =
                minutosPorDia == null
                        ? null
                        : minutosPorDia.stream().map(PadraoDeJornadaDTO::inteiro).toList();
        return new PadraoDeJornada(minutos, referencia, feriadoAbate);
    }

    public static PadraoDeJornadaDTO de(PadraoDeJornada padrao) {
        return padrao == null
                ? null
                : new PadraoDeJornadaDTO(
                        padrao.minutosPorDia().stream().map(BigDecimal::valueOf).toList(),
                        padrao.referencia(),
                        padrao.feriadoAbate());
    }

    private static Integer inteiro(BigDecimal minutos) {
        if (minutos == null) {
            throw new IllegalArgumentException("Informe os minutos de cada dia do ciclo.");
        }
        try {
            return minutos.intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Os minutos de cada dia são números inteiros.");
        }
    }
}
