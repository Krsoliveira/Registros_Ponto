package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PoliticaDeSenhaTest {

    private static void recusa(String senha, String trecho) {
        assertThatThrownBy(() -> PoliticaDeSenha.validar(senha, "M100", "M100"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(trecho);
    }

    @Test
    @DisplayName("aceita senha longa sem exigir letra, número ou símbolo")
    void aceitaSemRegrasDeComposicao() {
        assertThatCode(() -> PoliticaDeSenha.validar("cavalo-bateria-grampo", "M100", "M100"))
                .doesNotThrowAnyException();
        assertThatCode(() -> PoliticaDeSenha.validar("so letras minusculas ok", "M100", "M100"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("recusa vazia, nula e curta")
    void recusaVaziaECurta() {
        recusa(null, "Informe");
        recusa("   ", "Informe");
        recusa("curta123", "ao menos 10");
        recusa("123456789", "ao menos 10");
    }

    @Test
    @DisplayName("10 caracteres bastam, e o comprimento conta caracteres, não bytes")
    void comprimentoMinimoEmCaracteres() {
        assertThatCode(() -> PoliticaDeSenha.validar("ação-ç-ñ-ü", "M100", "M100"))
                .doesNotThrowAnyException();
        assertThatCode(() -> PoliticaDeSenha.validar("abcdefghi!", "M100", "M100"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("passa de 72 bytes é recusada (o BCrypt só distingue os 72 primeiros)")
    void maximoDe72Bytes() {
        assertThatCode(() -> PoliticaDeSenha.validar("abcdefgh".repeat(9), "M100", "M100"))
                .doesNotThrowAnyException();
        recusa("a".repeat(73) + "b", "longa demais");
        recusa("ç".repeat(37), "longa demais");
    }

    @Test
    @DisplayName("não pode ser igual ao login nem à matrícula, em qualquer caixa")
    void diferenteDoLoginEDaMatricula() {
        assertThatThrownBy(() -> PoliticaDeSenha.validar("MATRICULA-10", "matricula-10", "X"))
                .hasMessageContaining("login nem à matrícula");
        assertThatThrownBy(() -> PoliticaDeSenha.validar("1234500000", "ana", "1234500000"))
                .hasMessageContaining("login nem à matrícula");
    }

    @Test
    @DisplayName("recusa senhas comuns e caractere repetido")
    void recusaComuns() {
        recusa("1234567890", "muito comum");
        recusa("QwertyUiop", "muito comum");
        recusa("Senha12345", "muito comum");
        recusa("aaaaaaaaaaaa", "muito comum");
        recusa("0000000000", "muito comum");
    }

    @Test
    @DisplayName("cabeNoBcrypt reflete o limite de 72 bytes")
    void cabeNoBcrypt() {
        assertThat(PoliticaDeSenha.cabeNoBcrypt("a".repeat(72))).isTrue();
        assertThat(PoliticaDeSenha.cabeNoBcrypt("a".repeat(73))).isFalse();
        assertThat(PoliticaDeSenha.cabeNoBcrypt(null)).isFalse();
    }
}
