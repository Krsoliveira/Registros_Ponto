package com.app.registro_ponto.seguranca;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LimitadorDeFalhasTest {

    private static final Duration JANELA = Duration.ofMinutes(15);

    /** Relógio que só anda quando o teste manda. */
    private static final class RelogioManual extends Clock {
        private Instant agora = Instant.parse("2026-01-05T11:00:00Z");

        void avancar(Duration d) {
            agora = agora.plus(d);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    private final RelogioManual relogio = new RelogioManual();

    private LimitadorDeFalhas limitador(int limite, int teto) {
        return new LimitadorDeFalhas(limite, JANELA, teto, relogio);
    }

    @Test
    @DisplayName("bloqueia ao atingir o limite e só então")
    void bloqueiaNoLimite() {
        LimitadorDeFalhas l = limitador(3, 100);

        assertThat(l.registrar("a")).isFalse();
        assertThat(l.registrar("a")).isFalse();
        assertThat(l.esperaRestante("a")).isZero();
        assertThat(l.registrar("a")).isTrue();
        assertThat(l.esperaRestante("a")).isPositive();
    }

    @Test
    @DisplayName("a espera restante conta a partir da falha mais antiga da janela")
    void esperaRestante() {
        LimitadorDeFalhas l = limitador(2, 100);
        l.registrar("a");
        relogio.avancar(Duration.ofMinutes(5));
        l.registrar("a");

        assertThat(l.esperaRestante("a")).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    @DisplayName("o bloqueio expira quando a janela passa")
    void expira() {
        LimitadorDeFalhas l = limitador(2, 100);
        l.registrar("a");
        l.registrar("a");
        assertThat(l.esperaRestante("a")).isPositive();

        relogio.avancar(JANELA);

        assertThat(l.esperaRestante("a")).isZero();
        assertThat(l.registrar("a")).isFalse();
    }

    @Test
    @DisplayName("falhas antigas não somam com as novas")
    void falhasAntigasSaem() {
        LimitadorDeFalhas l = limitador(3, 100);
        l.registrar("a");
        l.registrar("a");
        relogio.avancar(JANELA.plusSeconds(1));

        assertThat(l.registrar("a")).isFalse();
        assertThat(l.esperaRestante("a")).isZero();
    }

    @Test
    @DisplayName("chaves diferentes não se afetam, e limpar zera a chave")
    void isolamentoELimpeza() {
        LimitadorDeFalhas l = limitador(1, 100);
        l.registrar("a");

        assertThat(l.esperaRestante("a")).isPositive();
        assertThat(l.esperaRestante("b")).isZero();
        l.limpar("a");
        assertThat(l.esperaRestante("a")).isZero();
    }

    @Test
    @DisplayName("o número de chaves tem teto: dado do cliente não faz a memória crescer")
    void tetoDeChaves() {
        LimitadorDeFalhas l = limitador(3, 50);

        for (int i = 0; i < 5000; i++) {
            l.registrar("login-" + i);
        }

        assertThat(l.quantidadeDeChaves()).isLessThanOrEqualTo(50);
    }

    @Test
    @DisplayName("ao passar do teto, as chaves expiradas saem antes das ativas")
    void expiradasSaemPrimeiro() {
        LimitadorDeFalhas l = limitador(1, 3);
        l.registrar("velha-1");
        l.registrar("velha-2");
        relogio.avancar(JANELA.plusSeconds(1));
        l.registrar("nova-1");
        l.registrar("nova-2");
        l.registrar("nova-3");

        assertThat(l.esperaRestante("nova-1")).isPositive();
        assertThat(l.esperaRestante("nova-3")).isPositive();
        assertThat(l.quantidadeDeChaves()).isLessThanOrEqualTo(3);
    }
}
