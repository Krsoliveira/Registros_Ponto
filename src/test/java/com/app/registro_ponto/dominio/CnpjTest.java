package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CnpjTest {

    /** CNPJ numérico de exemplo com dígitos verificadores corretos. */
    private static final String NUMERICO = "11222333000181";

    /** Exemplo oficial da Receita Federal e do Serpro para o CNPJ alfanumérico (julho de 2026). */
    private static final String ALFANUMERICO = "12ABC34501DE35";

    @Test
    @DisplayName("aceita CNPJ numérico")
    void aceitaNumerico() {
        assertThat(Cnpj.tentar(NUMERICO)).isPresent();
    }

    @Test
    @DisplayName("aceita o CNPJ alfanumérico do exemplo oficial")
    void aceitaAlfanumerico() {
        assertThat(Cnpj.tentar(ALFANUMERICO)).isPresent();
    }

    @Test
    @DisplayName("aceita a máscara e minúsculas, guardando em maiúsculas e sem pontuação")
    void normaliza() {
        assertThat(Cnpj.de("12.abc.345/01de-35").valor()).isEqualTo(ALFANUMERICO);
        assertThat(Cnpj.de("11.222.333/0001-81").valor()).isEqualTo(NUMERICO);
    }

    @ParameterizedTest(name = "\"{0}\" é recusado")
    @ValueSource(
            strings = {
                "11222333000180", // dígito verificador errado
                "11222333000191", // segundo dígito errado
                "12ABC34501DE36", // alfanumérico com dígito errado
                "12ABC34501DE3", // 13 caracteres
                "12ABC34501DE355", // 15 caracteres
                "11111111111111", // todos iguais
                "00000000000000",
                "12ABC34501DEAB", // letras nos dígitos verificadores
                "12ABC3450$DE35", // símbolo
                "11-222-333-0001-81", // pontuação fora do lugar
                "11.222.333/0001-81-" // sobra na ponta
            })
    void recusaInvalidos(String entrada) {
        assertThat(Cnpj.tentar(entrada)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\" é recusado")
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void recusaVazioENulo(String entrada) {
        assertThat(Cnpj.tentar(entrada)).isEmpty();
    }

    @Test
    @DisplayName("a mensagem de erro não repete o valor informado")
    void erroNaoVazaOValor() {
        assertThatThrownBy(() -> Cnpj.de("11222333000180"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CNPJ inválido.");
    }
}
