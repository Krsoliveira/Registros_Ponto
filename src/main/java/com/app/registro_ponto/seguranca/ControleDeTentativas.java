package com.app.registro_ponto.seguranca;

import java.time.Duration;

/**
 * Porta do limite de tentativas de login. Hoje a implementação é em memória (uma instância); uma
 * aplicação com várias instâncias troca só a implementação (por exemplo, por um contador
 * compartilhado), sem mexer em quem a usa.
 */
public interface ControleDeTentativas {

    /** Quanto o par login e IP precisa esperar para tentar de novo; zero se pode tentar. */
    Duration bloqueadoPor(String login, String ip);

    void registrarFalha(String login, String ip);

    void registrarSucesso(String login, String ip);

    /**
     * Quanto o IP precisa esperar para pedir ajuda com a senha de novo. Limite só por IP e à parte
     * do login: o login digitado não identifica ninguém, e um balde compartilhado deixaria uma
     * pessoa esgotar o recurso para todos ou trancar o login do próprio IP.
     */
    Duration pedidoDeSenhaBloqueadoPor(String ip);

    void registrarPedidoDeSenha(String ip);
}
