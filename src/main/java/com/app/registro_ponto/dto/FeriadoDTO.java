package com.app.registro_ponto.dto;

import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.servico.CalendarioServico.DataDoCalendario;
import java.time.LocalDate;

/**
 * Uma data do calendário de um estabelecimento. {@code nacional} = calculada pelo sistema (sem id,
 * não se remove); senão, cadastrada pelo administrador.
 */
public record FeriadoDTO(Long id, LocalDate data, String nome, Tipo tipo, boolean nacional) {

    public static FeriadoDTO de(DataDoCalendario d) {
        return new FeriadoDTO(d.id(), d.data(), d.nome(), d.tipo(), d.nacional());
    }
}
