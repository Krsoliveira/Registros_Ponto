package com.app.registro_ponto.dto;

import java.time.LocalDate;

/**
 * Feriado estadual, municipal ou facultativo para um estabelecimento. tipo: FERIADO | FACULTATIVO.
 */
public record FeriadoCadastroDTO(
        Long estabelecimentoId, LocalDate data, String nome, String tipo) {}
