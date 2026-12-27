package com.app.registro_ponto.modelo;

/**
 * Tipos de evento da trilha (RN-06). A T6 completa acrescenta os de cadastro e de ajuste de
 * relógio.
 */
public enum TipoEvento {
    /** Alguém que não é o próprio funcionário consultou a localização das marcações dele. */
    CONSULTA_LOCALIZACAO,
    INCLUSAO_DE_MARCACAO,
    /** Escala nova do RH. */
    ESCALA_CRIADA,
    ESCALA_ATUALIZADA,
    ESCALA_DESATIVADA,
    /** O RH desconsiderou uma marcação (a original continua gravada e deixa de contar). */
    MARCACAO_DESCONSIDERADA,
    FERIAS_CADASTRADAS,
    FERIAS_CANCELADAS
}
