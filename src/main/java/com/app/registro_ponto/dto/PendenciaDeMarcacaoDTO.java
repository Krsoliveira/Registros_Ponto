package com.app.registro_ponto.dto;

/**
 * Uma marcação que ficou sem par (entrada sem saída ou saída sem entrada). {@code dia} em ISO
 * (yyyy-MM-dd), {@code hora} em HH:mm no fuso da aplicação; {@code mensagem} já vem pronta para a
 * tela.
 */
public record PendenciaDeMarcacaoDTO(
        String dia, String tipo, String hora, String marcacao, String mensagem) {}
