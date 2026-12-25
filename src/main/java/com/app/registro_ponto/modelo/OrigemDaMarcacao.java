package com.app.registro_ponto.modelo;

/** De onde vem a marcação que um tratamento alcança. */
public enum OrigemDaMarcacao {
    /** Marcação original do REP ({@code registros_ponto}). */
    REGISTRO,
    /** Marcação incluída depois ({@code tratamento_marcacao}). */
    INCLUSAO
}
