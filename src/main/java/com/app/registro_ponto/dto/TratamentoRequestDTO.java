package com.app.registro_ponto.dto;

import java.util.List;

/**
 * Pedido de tratamento feito pelo RH: o que desconsiderar de um funcionário, com <b>um só
 * motivo</b>. {@code origem} é {@code REGISTRO} (marcação original) ou {@code INCLUSAO}. {@code
 * incluir} faz parte do contrato e ainda é recusado: aceitar o campo em silêncio faria uma
 * substituição virar só uma desconsideração.
 */
public record TratamentoRequestDTO(
        String matricula, List<Alvo> desconsiderar, List<Object> incluir, String motivo) {

    public record Alvo(String origem, Long id) {}
}
