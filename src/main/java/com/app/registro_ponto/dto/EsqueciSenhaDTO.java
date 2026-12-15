package com.app.registro_ponto.dto;

/** Login informado na tela "Esqueci minha senha"; o RH atende pelo painel (sem e-mail). */
public class EsqueciSenhaDTO {

    private String login;

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }
}
