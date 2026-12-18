package com.app.registro_ponto.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** O que um pedido de tratamento gravou. */
public record TratamentoResultadoDTO(
        UUID pedidoId, List<Desconsiderada> desconsideradas, List<RegistroPontoDTO> incluidas) {

    public record Desconsiderada(
            String origem, Long id, String tipoMarcacao, LocalDateTime dataHora) {}
}
