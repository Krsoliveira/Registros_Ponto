package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TextoLivreTest {

    @Test
    @DisplayName("um emoji conta como um caractere, como no banco")
    void tamanho() {
        assertThat(TextoLivre.tamanho("ab\uD83D\uDE00")).isEqualTo(3);
    }

    @Test
    @DisplayName("quebra de linha e tabulação passam; os outros controles, não")
    void controle() {
        assertThat(TextoLivre.temControle("a\n\r\tb")).isFalse();
        assertThat(TextoLivre.temControle("a\u0000b")).isTrue();
        assertThat(TextoLivre.temControle("a\u0007b")).isTrue();
    }

    @Test
    @DisplayName("espaço não separável, caractere invisível e símbolo não são letra nem dígito")
    void letraOuDigito() {
        assertThat(TextoLivre.temLetraOuDigito("\u00a0\u200b!!")).isFalse();
        assertThat(TextoLivre.temLetraOuDigito("... 1")).isTrue();
        assertThat(TextoLivre.temLetraOuDigito("é")).isTrue();
    }
}
