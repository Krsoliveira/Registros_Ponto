package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Escala;
import java.time.LocalTime;

/**
 * Escala nomeada de um estabelecimento. Os horários entram como {@code HH:mm} e saem como {@code
 * HH:mm:ss}. O estabelecimento só se informa ao criar: depois dele a escala não muda de lugar.
 */
public record EscalaDTO(
        Long id,
        Long estabelecimentoId,
        String nome,
        LocalTime entrada,
        LocalTime saidaIntervalo,
        LocalTime retornoIntervalo,
        LocalTime saidaFinal,
        Boolean ativa) {

    public static EscalaDTO de(Escala escala) {
        return new EscalaDTO(
                escala.getId(),
                escala.getEstabelecimentoId(),
                escala.getNome(),
                escala.getEntrada(),
                escala.getSaidaIntervalo(),
                escala.getRetornoIntervalo(),
                escala.getSaidaFinal(),
                escala.isAtiva());
    }
}
