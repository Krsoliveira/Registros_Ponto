package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalendarioNacional.Data;
import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CalendarioNacionalTest {

    private static List<LocalDate> datasDo(int ano, Tipo tipo) {
        return CalendarioNacional.doAno(ano).stream()
                .filter(d -> d.tipo() == tipo)
                .map(Data::data)
                .toList();
    }

    @ParameterizedTest(name = "Páscoa de {0} = {1}")
    @CsvSource({
        "2000, 2000-04-23",
        "2019, 2019-04-21",
        "2024, 2024-03-31",
        "2025, 2025-04-20",
        "2026, 2026-04-05",
        "2027, 2027-03-28",
        "2038, 2038-04-25"
    })
    void pascoa(int ano, LocalDate esperada) {
        assertThat(CalendarioNacional.pascoa(ano)).isEqualTo(esperada);
    }

    @Test
    @DisplayName("2026: dez feriados nacionais, com a Paixão de Cristo em 3 de abril")
    void feriadosDe2026() {
        assertThat(datasDo(2026, Tipo.FERIADO))
                .containsExactly(
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 4, 3),
                        LocalDate.of(2026, 4, 21),
                        LocalDate.of(2026, 5, 1),
                        LocalDate.of(2026, 9, 7),
                        LocalDate.of(2026, 10, 12),
                        LocalDate.of(2026, 11, 2),
                        LocalDate.of(2026, 11, 15),
                        LocalDate.of(2026, 11, 20),
                        LocalDate.of(2026, 12, 25));
    }

    @Test
    @DisplayName("2026: Carnaval, Quarta de Cinzas e Corpus Christi são pontos facultativos")
    void facultativosDe2026() {
        assertThat(datasDo(2026, Tipo.FACULTATIVO))
                .containsExactly(
                        LocalDate.of(2026, 2, 16),
                        LocalDate.of(2026, 2, 17),
                        LocalDate.of(2026, 2, 18),
                        LocalDate.of(2026, 6, 4));
    }

    @Test
    @DisplayName("o 20 de novembro é nacional só a partir de 2024 (Lei 14.759/2023)")
    void vinteDeNovembroDesde2024() {
        assertThat(datasDo(2023, Tipo.FERIADO)).doesNotContain(LocalDate.of(2023, 11, 20));
        assertThat(datasDo(2024, Tipo.FERIADO)).contains(LocalDate.of(2024, 11, 20));
    }

    @Test
    @DisplayName("as datas saem em ordem")
    void emOrdem() {
        List<LocalDate> datas = CalendarioNacional.doAno(2027).stream().map(Data::data).toList();
        assertThat(datas).isSorted();
    }
}
