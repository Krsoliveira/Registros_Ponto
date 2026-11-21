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
}
