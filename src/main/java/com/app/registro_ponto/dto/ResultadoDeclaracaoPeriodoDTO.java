package com.app.registro_ponto.dto;

import java.util.List;

/**
 * O que a declaração de período fez: os dias preenchidos, os dias pulados com o motivo e quantas
 * marcações entraram.
 */
public record ResultadoDeclaracaoPeriodoDTO(
        List<String> diasPreenchidos, List<String> diasIgnorados, int inclusoes) {}
