package com.app.registro_ponto.dominio;

/**
 * Quantos dias para trás o sistema olha marcação incompleta e aceita a inclusão de uma marcação
 * esquecida. Um só número para os dois: o que é avisado como pendência pode ser incluído.
 */
public final class JanelaDeTratamento {

    public static final int DIAS = 30;

    private JanelaDeTratamento() {}
}
