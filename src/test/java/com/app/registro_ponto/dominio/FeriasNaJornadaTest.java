package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class FeriasNaJornadaTest {
    private static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 2);

    @Test
    void zeraSomenteOsDiasDeFeriasNaJornadaSemanal() {
        var dias =
                new DiasDoFuncionario(
                        CalculoDaJornada.DESDE_SEMPRE,
                        d -> false,
                        d -> !d.isBefore(SEGUNDA.plusDays(1)) && !d.isAfter(SEGUNDA.plusDays(2)));
        var vigencias =
                List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(40)));
        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, SEGUNDA.plusDays(6), dias))
                .isEqualTo(24);
        assertThat(CalculoDaJornada.horasNoDia(vigencias, SEGUNDA.plusDays(3), dias)).isEqualTo(8);
    }

    @Test
    void cicloETurnoEmFeriadoTambemZeram() {
        var padrao = new PadraoDeJornada(List.of(660, 0), SEGUNDA, false);
        var vigencias =
                List.of(
                        new Vigencia(
                                CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(38.5), padrao));
        var dias = new DiasDoFuncionario(CalculoDaJornada.DESDE_SEMPRE, d -> true, SEGUNDA::equals);
        assertThat(CalculoDaJornada.horasNoDia(vigencias, SEGUNDA, dias)).isZero();
        assertThat(CalculoDaJornada.horasNoDia(vigencias, SEGUNDA.plusDays(2), dias)).isEqualTo(11);
    }
}
