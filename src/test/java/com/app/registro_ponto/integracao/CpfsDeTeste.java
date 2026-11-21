package com.app.registro_ponto.integracao;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Gera CPFs com dígitos verificadores corretos para os testes, sem nunca usar CPF de pessoa real. O
 * cálculo é independente do validador de produção, de propósito: se os dois divergirem, um teste
 * quebra.
 */
public final class CpfsDeTeste {

    private static final AtomicLong SEQUENCIA = new AtomicLong(100_000_000L);

    private CpfsDeTeste() {}

    /** Um CPF válido, diferente a cada chamada, só com dígitos. */
    public static String proximo() {
        String base = String.format("%09d", SEQUENCIA.incrementAndGet());
        String comPrimeiro = base + verificador(base, 10);
        return comPrimeiro + verificador(comPrimeiro, 11);
    }

    private static int verificador(String digitos, int pesoInicial) {
        int soma = 0;
        for (int i = 0; i < digitos.length(); i++) {
            soma += (digitos.charAt(i) - '0') * (pesoInicial - i);
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }
}
