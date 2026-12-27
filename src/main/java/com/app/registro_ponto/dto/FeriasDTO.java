package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.FeriasCancelamento.Motivo;
import com.app.registro_ponto.modelo.FeriasPeriodo;
import java.time.LocalDate;

public record FeriasDTO(
        Long id,
        Long funcionarioId,
        LocalDate inicio,
        LocalDate fim,
        LocalDate canceladaDesde,
        Motivo motivo) {
    public record Criar(Long funcionarioId, LocalDate inicio, LocalDate fim) {}

    public record Cancelar(LocalDate efetivoDesde, Motivo motivo) {}

    public record Ocorrencia(LocalDate data, long marcacoes) {}

    public static FeriasDTO de(FeriasPeriodo f) {
        var c = f.getCancelamento();
        return new FeriasDTO(
                f.getId(),
                f.getFuncionarioId(),
                f.getInicio(),
                f.getFim(),
                c == null ? null : c.getEfetivoDesde(),
                c == null ? null : c.getMotivo());
    }
}
