package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.dominio.HashMarcacao.Dados;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Os hashes esperados foram calculados à parte, em Python (hashlib), sobre a serialização descrita
 * no adendo do ADR-0002. Se a fórmula mudar, estes testes quebram de propósito: mudar a fórmula
 * exige nova versão do hash.
 */
class HashMarcacaoTest {

    private static final String DOCUMENTO = "11222333000181";
    private static final String HASH_1 =
            "c7542e6fc90413cf9e634520e0bd72d2ce35a53812c3443a872f5a27668894d6";
    private static final String HASH_2 =
            "24bf6004d9c36798dc99480569228eb2b90577679e85626496182bf9fa984b31";
    private static final String HASH_3 =
            "959d930291845b413b8ba630a67ff3e0ddcb544accde49383e975fb080adc333";

    private static Dados primeira() {
        return new Dados(
                1,
                "52998224725",
                Instant.parse("2026-11-21T09:30:15.123456Z"),
                -180,
                Instant.parse("2026-11-21T09:30:15.234567Z"),
                "ENTRADA",
                DOCUMENTO,
                HashMarcacao.HASH_INICIAL);
    }

    @Test
    @DisplayName(
            "a primeira marcação usa 64 zeros como hash anterior e bate com o vetor de referência")
    void primeiraDaCadeia() {
        assertThat(HashMarcacao.HASH_INICIAL).isEqualTo("0".repeat(64));
        assertThat(HashMarcacao.calcular(primeira())).isEqualTo(HASH_1);
    }

    @Test
    @DisplayName("a segunda encadeia no hash da primeira; CPF ausente entra como vazio")
    void segundaEncadeia() {
        Dados segunda =
                new Dados(
                        2,
                        null,
                        Instant.parse("2026-11-21T17:45:00.000001Z"),
                        -180,
                        Instant.parse("2026-11-21T17:45:00.000002Z"),
                        "SAIDA_FINAL",
                        DOCUMENTO,
                        HASH_1);

        assertThat(HashMarcacao.calcular(segunda)).isEqualTo(HASH_2);
    }

    @Test
    @DisplayName("CNPJ alfanumérico e fuso zero seguem a mesma fórmula")
    void documentoAlfanumericoEFusoZero() {
        Dados terceira =
                new Dados(
                        3,
                        "52998224725",
                        Instant.parse("2026-01-05T03:00:00Z"),
                        0,
                        Instant.parse("2026-01-05T03:00:00Z"),
                        "ENTRADA",
                        "12ABC34501DE35",
                        HASH_2);

        assertThat(HashMarcacao.calcular(terceira)).isEqualTo(HASH_3);
    }

    @Test
    @DisplayName("nanossegundos são truncados para microssegundos antes do hash")
    void truncaParaMicrossegundos() {
        Dados comNanos =
                new Dados(
                        1,
                        "52998224725",
                        Instant.parse("2026-11-21T09:30:15.123456789Z"),
                        -180,
                        Instant.parse("2026-11-21T09:30:15.234567999Z"),
                        "ENTRADA",
                        DOCUMENTO,
                        HashMarcacao.HASH_INICIAL);

        assertThat(HashMarcacao.calcular(comNanos)).isEqualTo(HASH_1);
    }

    @Test
    @DisplayName("alterar qualquer campo muda o hash")
    void qualquerCampoMudaOHash() {
        Dados base = primeira();
        String original = HashMarcacao.calcular(base);

        assertThat(HashMarcacao.calcular(base.comNsr(2))).isNotEqualTo(original);
        assertThat(HashMarcacao.calcular(base.comCpf("11144477735"))).isNotEqualTo(original);
        assertThat(HashMarcacao.calcular(base.comTipo("SAIDA_FINAL"))).isNotEqualTo(original);
        assertThat(HashMarcacao.calcular(base.comFusoMinutos(-120))).isNotEqualTo(original);
        assertThat(HashMarcacao.calcular(base.comHashAnterior("a".repeat(64))))
                .isNotEqualTo(original);
        assertThat(HashMarcacao.calcular(base.comDocumento("11222333000262")))
                .isNotEqualTo(original);
        assertThat(
                        HashMarcacao.calcular(
                                base.comInstanteMarcacao(
                                        Instant.parse("2026-11-21T09:30:15.123457Z"))))
                .isNotEqualTo(original);
        assertThat(
                        HashMarcacao.calcular(
                                base.comInstanteGravacao(
                                        Instant.parse("2026-11-21T09:30:15.234568Z"))))
                .isNotEqualTo(original);
    }

    @Test
    @DisplayName("o hash tem sempre 64 hexadecimais minúsculos")
    void formaDoHash() {
        assertThat(HashMarcacao.calcular(primeira())).matches("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("hash anterior fora do formato é recusado")
    void hashAnteriorInvalido() {
        assertThatThrownBy(() -> HashMarcacao.calcular(primeira().comHashAnterior("curto")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Hash anterior inválido.");
        assertThatThrownBy(() -> HashMarcacao.calcular(primeira().comHashAnterior("A".repeat(64))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName(
            "campo com o separador no meio é recusado, para não haver ambiguidade na serialização")
    void separadorNosCampos() {
        assertThatThrownBy(() -> HashMarcacao.calcular(primeira().comTipo("A|B")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HashMarcacao.calcular(primeira().comDocumento("1|2")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a versão do algoritmo é 1")
    void versao() {
        assertThat(HashMarcacao.VERSAO).isEqualTo(1);
    }
}
