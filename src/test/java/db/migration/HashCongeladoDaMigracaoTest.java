package db.migration;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.HashMarcacao;
import java.time.Instant;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A cópia congelada do hash v1 na V4 tem que dar o mesmo resultado que o código da aplicação. */
class HashCongeladoDaMigracaoTest {

    private static final String[] TIPOS = {"ENTRADA", "SAIDA_INTERVALO", "SAIDA_FINAL"};

    @Test
    @DisplayName("é igual ao HashMarcacao para entradas variadas, com e sem CPF")
    void igualAoHashDaAplicacao() {
        Random sorteio = new Random(42);
        String anterior = HashMarcacao.HASH_INICIAL;
        for (int i = 1; i <= 500; i++) {
            String cpf =
                    i % 3 == 0 ? null : String.format("%011d", sorteio.nextLong(100_000_000_000L));
            Instant marcacao =
                    Instant.ofEpochSecond(
                            1_700_000_000L + sorteio.nextInt(50_000_000),
                            sorteio.nextInt(1_000_000_000));
            Instant gravacao = marcacao.plusNanos(sorteio.nextInt(2_000_000));
            int fuso = i % 2 == 0 ? -180 : -120;
            String tipo = TIPOS[i % TIPOS.length];

            String congelado =
                    MigracaoMarcacoesLegadas.hashV1(
                            i, cpf, marcacao, fuso, gravacao, tipo, "11222333000181", anterior);
            String daAplicacao =
                    HashMarcacao.calcular(
                            new HashMarcacao.Dados(
                                    i,
                                    cpf,
                                    marcacao,
                                    fuso,
                                    gravacao,
                                    tipo,
                                    "11222333000181",
                                    anterior));

            assertThat(congelado).isEqualTo(daAplicacao);
            anterior = congelado;
        }
    }
}
