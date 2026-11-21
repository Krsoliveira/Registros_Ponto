package com.app.registro_ponto.integracao;

import java.util.concurrent.atomic.AtomicLong;

/** Gera CNPJs numéricos válidos e diferentes a cada chamada, só para os testes. */
public final class CnpjsDeTeste {

    private static final AtomicLong SEQUENCIA = new AtomicLong(10_000_000L);
    private static final int[] PESOS_PRIMEIRO = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] PESOS_SEGUNDO = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private CnpjsDeTeste() {}

    /** Oito dígitos da sequência, filial 0001 e os dois verificadores. */
    public static String proximo() {
        String base = String.format("%08d", SEQUENCIA.incrementAndGet()) + "0001";
        String comPrimeiro = base + verificador(base, PESOS_PRIMEIRO);
        return comPrimeiro + verificador(comPrimeiro, PESOS_SEGUNDO);
    }

    private static int verificador(String digitos, int[] pesos) {
        int soma = 0;
        for (int i = 0; i < pesos.length; i++) {
            soma += (digitos.charAt(i) - '0') * pesos[i];
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }
}
