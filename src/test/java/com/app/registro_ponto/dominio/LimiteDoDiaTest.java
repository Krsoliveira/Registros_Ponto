package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LimiteDoDiaTest {

    private static final LocalDate DIA = LocalDate.of(2026, 11, 24);

    @Test
    @DisplayName("até as 23:30 em ponto está dentro do limite")
    void ateOLimite() {
        assertThat(LimiteDoDia.passou(DIA.atTime(8, 0))).isFalse();
        assertThat(LimiteDoDia.passou(DIA.atTime(23, 29))).isFalse();
        assertThat(LimiteDoDia.passou(DIA.atTime(23, 30))).isFalse();
    }

    @Test
    @DisplayName("depois das 23:30 passou do limite, até o último instante do dia")
    void depoisDoLimite() {
        assertThat(LimiteDoDia.passou(DIA.atTime(23, 30, 1))).isTrue();
        assertThat(LimiteDoDia.passou(DIA.atTime(23, 31))).isTrue();
        assertThat(LimiteDoDia.passou(DIA.atTime(LocalTime.MAX))).isTrue();
    }

    @Test
    @DisplayName("a madrugada do dia seguinte começa dentro do limite")
    void madrugada() {
        assertThat(LimiteDoDia.passou(DIA.plusDays(1).atTime(0, 0))).isFalse();
    }
}
