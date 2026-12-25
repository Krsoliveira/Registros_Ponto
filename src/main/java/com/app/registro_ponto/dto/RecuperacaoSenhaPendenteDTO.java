package com.app.registro_ponto.dto;

import java.time.Instant;

/** Um pedido pendente na fila do RH: só quem é, qual perfil e quando pediu. */
public record RecuperacaoSenhaPendenteDTO(
        Long id,
        Long usuarioId,
        String login,
        String nome,
        Long funcionarioId,
        String perfil,
        Instant solicitadoEm) {}
