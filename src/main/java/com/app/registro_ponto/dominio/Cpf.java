package com.app.registro_ponto.dominio;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * CPF válido, guardado só com os 11 dígitos. Dado pessoal: o valor completo nunca aparece em
 * mensagem de erro nem em {@code toString}; para exibição use {@link #mascarado()}.
 */
public final class Cpf {

    public static final int TAMANHO = 11;
    private static final int PRIMEIRO_PESO = 10;
    private static final int SEGUNDO_PESO = 11;
    private static final int MODULO = 11;
    private static final Pattern FORMA_ACEITA =
            Pattern.compile("\\d{11}|\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}");

    private final String digitos;

    private Cpf(String digitos) {
        this.digitos = digitos;
    }

    /** Valida e devolve o CPF; em caso de falha a mensagem não repete o valor informado. */
    public static Cpf de(String entrada) {
        if (entrada == null || entrada.isBlank()) {
            throw new IllegalArgumentException("CPF é obrigatório.");
        }
        return tentar(entrada).orElseThrow(() -> new IllegalArgumentException("CPF inválido."));
    }

    public static Optional<Cpf> tentar(String entrada) {
        if (entrada == null) {
            return Optional.empty();
        }
        String informado = entrada.trim();
        if (!FORMA_ACEITA.matcher(informado).matches()) {
            return Optional.empty();
        }
        String soDigitos = informado.replaceAll("[.\\-]", "");
        if (todosIguais(soDigitos)) {
            return Optional.empty();
        }
        boolean confere =
                digitoVerificador(soDigitos, PRIMEIRO_PESO) == valor(soDigitos, TAMANHO - 2)
                        && digitoVerificador(soDigitos, SEGUNDO_PESO)
                                == valor(soDigitos, TAMANHO - 1);
        return confere ? Optional.of(new Cpf(soDigitos)) : Optional.empty();
    }

    /** Forma exibível de um CPF já guardado: os 3 primeiros e os 2 últimos dígitos. */
    public static String mascarar(String digitos) {
        if (digitos == null || digitos.length() != TAMANHO) {
            return null;
        }
        return digitos.substring(0, 3) + ".***.***-" + digitos.substring(TAMANHO - 2);
    }

    public String digitos() {
        return digitos;
    }

    public String mascarado() {
        return mascarar(digitos);
    }

    private static boolean todosIguais(String d) {
        return d.chars().distinct().count() == 1;
    }

    private static int valor(String d, int posicao) {
        return d.charAt(posicao) - '0';
    }

    private static int digitoVerificador(String d, int pesoInicial) {
        int soma = 0;
        int peso = pesoInicial;
        for (int i = 0; i < pesoInicial - 1; i++) {
            soma += valor(d, i) * peso--;
        }
        int resto = soma % MODULO;
        return resto < 2 ? 0 : MODULO - resto;
    }

    @Override
    public boolean equals(Object outro) {
        return outro instanceof Cpf cpf && digitos.equals(cpf.digitos);
    }

    @Override
    public int hashCode() {
        return digitos.hashCode();
    }

    @Override
    public String toString() {
        return mascarado();
    }
}
