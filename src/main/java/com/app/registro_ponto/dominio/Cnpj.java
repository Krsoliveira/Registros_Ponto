package com.app.registro_ponto.dominio;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * CNPJ válido, numérico ou alfanumérico (formato em vigor desde julho de 2026), guardado em
 * maiúsculas e sem pontuação. Cada caractere vale o seu código ASCII menos 48 (letras de A a Z
 * valem 17 a 42), e os dois últimos caracteres são dígitos verificadores pelo módulo 11.
 */
public final class Cnpj {

    public static final int TAMANHO = 14;
    private static final int BASE_ASCII = '0';
    private static final Pattern FORMA_ACEITA =
            Pattern.compile(
                    "[0-9A-Z]{12}[0-9]{2}|[0-9A-Z]{2}\\.[0-9A-Z]{3}\\.[0-9A-Z]{3}/[0-9A-Z]{4}-[0-9]{2}");
    private static final int MODULO = 11;
    private static final int[] PESOS_PRIMEIRO = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] PESOS_SEGUNDO = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private final String valor;

    private Cnpj(String valor) {
        this.valor = valor;
    }

    /** Valida e devolve o CNPJ; em caso de falha a mensagem não repete o valor informado. */
    public static Cnpj de(String entrada) {
        return tentar(entrada).orElseThrow(() -> new IllegalArgumentException("CNPJ inválido."));
    }

    public static Optional<Cnpj> tentar(String entrada) {
        if (entrada == null) {
            return Optional.empty();
        }
        String informado = entrada.trim().toUpperCase();
        if (!FORMA_ACEITA.matcher(informado).matches()) {
            return Optional.empty();
        }
        String limpo = informado.replaceAll("[.\\-/]", "");
        if (todosIguais(limpo)) {
            return Optional.empty();
        }
        boolean confere =
                digitoVerificador(limpo, PESOS_PRIMEIRO) == valor(limpo.charAt(TAMANHO - 2))
                        && digitoVerificador(limpo, PESOS_SEGUNDO)
                                == valor(limpo.charAt(TAMANHO - 1));
        return confere ? Optional.of(new Cnpj(limpo)) : Optional.empty();
    }

    public String valor() {
        return valor;
    }

    private static boolean todosIguais(String s) {
        return s.chars().distinct().count() == 1;
    }

    private static int valor(char c) {
        return c - BASE_ASCII;
    }

    private static int digitoVerificador(String s, int[] pesos) {
        int soma = 0;
        for (int i = 0; i < pesos.length; i++) {
            soma += valor(s.charAt(i)) * pesos[i];
        }
        int resto = soma % MODULO;
        return resto < 2 ? 0 : MODULO - resto;
    }

    @Override
    public boolean equals(Object outro) {
        return outro instanceof Cnpj cnpj && valor.equals(cnpj.valor);
    }

    @Override
    public int hashCode() {
        return valor.hashCode();
    }

    @Override
    public String toString() {
        return valor;
    }
}
