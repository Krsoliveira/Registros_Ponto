package com.app.registro_ponto.dto;

/**
 * Uma marcação de um funcionário como o RH a vê para tratá-la: só o que identifica o alvo do pedido
 * ({@code origem} + {@code id}) e o que ajuda a escolher. Não traz NSR, hash, coordenada nem local:
 * isso é da auditoria, não do tratamento.
 */
public record MarcacaoParaTratarDTO(
        Long id,
        String origem,
        String tipoMarcacao,
        String tipoLabel,
        String horaMarcacao,
        boolean desconsiderada,
        String motivoDaDesconsideracao) {}
