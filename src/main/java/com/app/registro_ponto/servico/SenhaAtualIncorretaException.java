package com.app.registro_ponto.servico;

/** A senha atual informada na troca não confere (erro de negócio previsto). */
public class SenhaAtualIncorretaException extends RuntimeException {

    public SenhaAtualIncorretaException() {
        super("Senha atual incorreta.");
    }
}
