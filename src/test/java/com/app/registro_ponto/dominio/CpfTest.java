package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CpfTest {

    /** CPF de exemplo conhecido por ter dígitos verificadores corretos (não é de pessoa real). */
    private static final String VALIDO = "52998224725";

    @Test
    @DisplayName("aceita CPF só com dígitos")
    void aceitaDigitos() {
        assertThat(Cpf.tentar(VALIDO)).isPresent();
    }

    @Test
    @DisplayName("aceita a máscara e guarda só os dígitos: as duas formas são o mesmo CPF")
    void normalizaMascara() {
        Cpf comMascara = Cpf.de("529.982.247-25");
        Cpf semMascara = Cpf.de(VALIDO);

        assertThat(comMascara.digitos()).isEqualTo(VALIDO);
        assertThat(comMascara).isEqualTo(semMascara);
        assertThat(comMascara).hasSameHashCodeAs(semMascara);
    }

    @Test
    @DisplayName("ignora espaços nas pontas")
    void ignoraEspacos() {
        assertThat(Cpf.de("  529.982.247-25  ").digitos()).isEqualTo(VALIDO);
    }

    @ParameterizedTest(name = "\"{0}\" é recusado")
    @ValueSource(
            strings = {
                "52998224724", // primeiro dígito verificador errado
                "52998224715", // segundo dígito verificador errado
                "12345678900", // dígitos verificadores errados
                "11111111111", // todos iguais passam na conta mas não existem
                "00000000000",
                "5299822472", // 10 dígitos
                "529982247250", // 12 dígitos
                "5299822472a", // letra
                "529-982-247-25-" // lixo
            })
    void recusaInvalidos(String entrada) {
        assertThat(Cpf.tentar(entrada)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\" é recusado")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void recusaVazioENulo(String entrada) {
        assertThat(Cpf.tentar(entrada)).isEmpty();
    }

    @Test
    @DisplayName("a mensagem de erro nunca repete o CPF informado")
    void erroNaoVazaOValor() {
        assertThatThrownBy(() -> Cpf.de("12345678900"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF inválido.")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("12345678900"));
    }

    @Test
    @DisplayName("CPF ausente tem mensagem própria")
    void erroDeAusencia() {
        assertThatThrownBy(() -> Cpf.de(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF é obrigatório.");
    }

    @Test
    @DisplayName("a forma mascarada mostra só os 3 primeiros e os 2 últimos dígitos")
    void mascarado() {
        assertThat(Cpf.de(VALIDO).mascarado()).isEqualTo("529.***.***-25");
    }

    @Test
    @DisplayName("toString usa a forma mascarada, para o CPF não vazar em log")
    void toStringNaoVaza() {
        assertThat(Cpf.de(VALIDO).toString()).isEqualTo("529.***.***-25").doesNotContain("98224");
    }

    @Test
    @DisplayName("mascarar um valor sem CPF devolve vazio, não quebra")
    void mascararNulo() {
        assertThat(Cpf.mascarar(null)).isNull();
        assertThat(Cpf.mascarar(VALIDO)).isEqualTo("529.***.***-25");
    }
}
