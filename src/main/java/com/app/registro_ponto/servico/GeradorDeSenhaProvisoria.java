package com.app.registro_ponto.servico;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

/**
 * Senha provisória aleatória, para o RH entregar ao funcionário uma única vez. Alfabeto sem
 * caracteres que se confundem ao ler (0/O, 1/l/I): 12 símbolos de 54 dão cerca de 69 bits.
 */
@Component
public class GeradorDeSenhaProvisoria {

    static final String ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    static final int TAMANHO = 12;

    private final SecureRandom aleatorio = new SecureRandom();

    public String gerar() {
        StringBuilder senha = new StringBuilder(TAMANHO);
        for (int i = 0; i < TAMANHO; i++) {
            senha.append(ALFABETO.charAt(aleatorio.nextInt(ALFABETO.length())));
        }
        return senha.toString();
    }
}
