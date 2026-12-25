package com.app.registro_ponto.dto;

import java.util.List;

/**
 * Pedido de tratamento feito pelo RH: o que desconsiderar de um funcionário, com <b>um só
 * motivo</b>. {@code origem} é {@code REGISTRO} (marcação original) ou {@code INCLUSAO}. {@code
 * incluir} traz as marcações certas: com {@code desconsiderar} é a substituição, sozinho é só
 * incluir. Os dois valem tudo ou nada.
 */
public record TratamentoRequestDTO(
        String matricula,
        List<Alvo> desconsiderar,
        List<InclusaoDeMarcacaoRequestDTO.NovaMarcacao> incluir,
        String motivo) {

    public record Alvo(String origem, Long id) {}
}
