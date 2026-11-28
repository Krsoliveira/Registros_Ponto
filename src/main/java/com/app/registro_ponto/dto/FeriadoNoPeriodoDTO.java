package com.app.registro_ponto.dto;

/**
 * Feriado ou ponto facultativo dentro do período do relatório (#148). {@code dia} em ISO
 * (yyyy-MM-dd); {@code trabalhado} = houve marcação no dia; {@code mensagem} já vem pronta para a
 * tela.
 */
public record FeriadoNoPeriodoDTO(
        String dia, String nome, String tipo, boolean trabalhado, String mensagem) {}
