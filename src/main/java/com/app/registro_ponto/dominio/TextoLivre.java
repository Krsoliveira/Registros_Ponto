package com.app.registro_ponto.dominio;

/**
 * Regras do texto que a pessoa digita para explicar uma correção (motivo e justificativa). O texto
 * é imutável depois de gravado, então precisa dizer alguma coisa e caber no banco.
 */
public final class TextoLivre {

    private TextoLivre() {}

    /** Caracteres como o banco conta: um emoji é um, e não dois como em {@code length()}. */
    public static int tamanho(String texto) {
        return texto.codePointCount(0, texto.length());
    }

    /** Controles que não sejam quebra de linha ou tabulação; o PostgreSQL recusa o NUL. */
    public static boolean temControle(String texto) {
        return texto.chars()
                .anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t');
    }

    /** Recusa o texto que só parece preenchido (espaço não separável, símbolos soltos). */
    public static boolean temLetraOuDigito(String texto) {
        return texto.codePoints().anyMatch(Character::isLetterOrDigit);
    }
}
