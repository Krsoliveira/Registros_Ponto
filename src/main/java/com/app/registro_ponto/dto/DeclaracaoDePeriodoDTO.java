package com.app.registro_ponto.dto;

import java.time.LocalDate;

/**
 * Pedido de declaração de um período em escala: o funcionário informa a escala, o intervalo de dias
 * e <b>uma só justificativa</b>. Os quatro horários de cada dia vêm da escala.
 */
public record DeclaracaoDePeriodoDTO(
        Long escalaId, LocalDate inicio, LocalDate fim, String justificativa) {}
