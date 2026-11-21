package com.app.registro_ponto.dominio;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Regras da senha escolhida (NIST SP 800-63B): comprimento mínimo, sem regras de composição, fora
 * de uma lista de senhas comuns e diferente do login e da matrícula. O máximo é de 72 bytes porque
 * o BCrypt só enxerga os 72 primeiros: acima disso, duas senhas diferentes valeriam como uma só.
 */
public final class PoliticaDeSenha {

    public static final int TAMANHO_MINIMO = 10;
    public static final int BYTES_MAXIMOS = 72;

    private static final Set<String> COMUNS =
            Set.of(
                    "1234567890",
                    "12345678910",
                    "0123456789",
                    "123456789a",
                    "a123456789",
                    "1234567890a",
                    "qwertyuiop",
                    "qwerty1234",
                    "qwerty12345",
                    "1q2w3e4r5t",
                    "1qaz2wsx3e",
                    "q1w2e3r4t5",
                    "abcdefghij",
                    "abc1234567",
                    "password12",
                    "password123",
                    "password1234",
                    "passw0rd123",
                    "p@ssw0rd123",
                    "senha12345",
                    "senha123456",
                    "senha@12345",
                    "senhasenha",
                    "mudar12345",
                    "mudar123456",
                    "mudar@123456",
                    "trocar123456",
                    "changeme12",
                    "changeme123",
                    "admin12345",
                    "admin123456",
                    "administrador",
                    "welcome123",
                    "welcome1234",
                    "letmein123",
                    "iloveyou12",
                    "iloveyou123",
                    "brasil1234",
                    "brasil12345",
                    "corinthians",
                    "flamengo123",
                    "palmeiras123");

    private PoliticaDeSenha() {}

    /** Lança {@link IllegalArgumentException} com o motivo, em português, se a senha não serve. */
    public static void validar(String senha, String login, String matricula) {
        if (senha == null || senha.isBlank()) {
            throw new IllegalArgumentException("Informe a senha.");
        }
        if (senha.codePointCount(0, senha.length()) < TAMANHO_MINIMO) {
            throw new IllegalArgumentException(
                    "A senha precisa ter ao menos " + TAMANHO_MINIMO + " caracteres.");
        }
        if (senha.getBytes(StandardCharsets.UTF_8).length > BYTES_MAXIMOS) {
            throw new IllegalArgumentException(
                    "A senha é longa demais: no máximo " + BYTES_MAXIMOS + " bytes.");
        }
        String normalizada = senha.trim().toLowerCase(Locale.ROOT);
        if (igual(normalizada, login) || igual(normalizada, matricula)) {
            throw new IllegalArgumentException(
                    "A senha não pode ser igual ao login nem à matrícula.");
        }
        if (comum(normalizada)) {
            throw new IllegalArgumentException("Essa senha é muito comum. Escolha outra.");
        }
    }

    /** Número de bytes da senha em UTF-8; o BCrypt só distingue os 72 primeiros. */
    public static boolean cabeNoBcrypt(String senha) {
        return senha != null && senha.getBytes(StandardCharsets.UTF_8).length <= BYTES_MAXIMOS;
    }

    private static boolean igual(String normalizada, String outro) {
        return outro != null && normalizada.equals(outro.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean comum(String normalizada) {
        return COMUNS.contains(normalizada) || normalizada.chars().distinct().count() == 1;
    }
}
