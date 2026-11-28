package com.app.registro_ponto.dominio;

import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * O expediente não passa das 23:30 (decisão de 2026-11-24, #128): não há turno que atravesse a
 * meia-noite. Marcar depois disso é aceito (RN-09, sem restrição de horário), mas fica sinalizado.
 */
public final class LimiteDoDia {

    public static final LocalTime HORA = LocalTime.of(23, 30);

    private LimiteDoDia() {}

    /** Hora local da marcação, no fuso do estabelecimento. */
    public static boolean passou(LocalDateTime horaLocal) {
        return horaLocal.toLocalTime().isAfter(HORA);
    }
}
