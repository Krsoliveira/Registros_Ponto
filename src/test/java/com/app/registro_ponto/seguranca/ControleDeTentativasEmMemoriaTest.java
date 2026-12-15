package com.app.registro_ponto.seguranca;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ControleDeTentativasEmMemoriaTest {

    private static final Clock RELOGIO =
            Clock.fixed(Instant.parse("2026-01-05T11:00:00Z"), ZoneId.of("UTC"));

    private ControleDeTentativasEmMemoria controle() {
        return new ControleDeTentativasEmMemoria(
                RELOGIO,
                20,
                Duration.ofMinutes(15),
                5,
                Duration.ofMinutes(15),
                30,
                Duration.ofHours(1),
                5,
                Duration.ofHours(1),
                1000);
    }

    private static void falhar(ControleDeTentativas c, String login, String ip, int vezes) {
        for (int i = 0; i < vezes; i++) {
            c.registrarFalha(login, ip);
        }
    }

    @Test
    @DisplayName("cinco falhas do mesmo login e IP bloqueiam esse par")
    void bloqueiaOParLoginEIp() {
        ControleDeTentativas c = controle();

        falhar(c, "ana", "10.0.0.1", 4);
        assertThat(c.bloqueadoPor("ana", "10.0.0.1")).isZero();
        falhar(c, "ana", "10.0.0.1", 1);

        assertThat(c.bloqueadoPor("ana", "10.0.0.1")).isPositive();
    }

    @Test
    @DisplayName("o atacante não tranca a conta de quem entra de outro IP")
    void outroIpNaoEBloqueado() {
        ControleDeTentativas c = controle();
        falhar(c, "ana", "10.0.0.1", 5);

        assertThat(c.bloqueadoPor("ana", "10.0.0.1")).isPositive();
        assertThat(c.bloqueadoPor("ana", "10.0.0.2")).isZero();
    }

    @Test
    @DisplayName("vinte falhas de um IP com logins diferentes bloqueiam o IP inteiro")
    void bloqueiaOIp() {
        ControleDeTentativas c = controle();
        for (int i = 0; i < 20; i++) {
            c.registrarFalha("conta-" + i, "10.0.0.9");
        }

        assertThat(c.bloqueadoPor("conta-nova", "10.0.0.9")).isPositive();
        assertThat(c.bloqueadoPor("conta-nova", "10.0.0.10")).isZero();
    }

    @Test
    @DisplayName("falhas de muitos IPs contra a mesma conta bloqueiam a conta (ataque distribuído)")
    void bloqueiaOLoginDistribuido() {
        ControleDeTentativas c = controle();
        for (int i = 0; i < 30; i++) {
            c.registrarFalha("ana", "10.1.0." + i);
        }

        assertThat(c.bloqueadoPor("ana", "10.9.9.9")).isPositive();
        assertThat(c.bloqueadoPor("beto", "10.9.9.9")).isZero();
    }

    @Test
    @DisplayName("o sucesso zera as falhas do par login e IP")
    void sucessoZeraOPar() {
        ControleDeTentativas c = controle();
        falhar(c, "ana", "10.0.0.1", 4);

        c.registrarSucesso("ana", "10.0.0.1");
        falhar(c, "ana", "10.0.0.1", 4);

        assertThat(c.bloqueadoPor("ana", "10.0.0.1")).isZero();
    }

    @Test
    @DisplayName("maiúsculas e espaços no login não driblam o limite")
    void loginNormalizado() {
        ControleDeTentativas c = controle();
        c.registrarFalha("Ana", "10.0.0.1");
        c.registrarFalha(" ana ", "10.0.0.1");
        c.registrarFalha("ANA", "10.0.0.1");
        c.registrarFalha("aNa", "10.0.0.1");
        c.registrarFalha("ana", "10.0.0.1");

        assertThat(c.bloqueadoPor("ana", "10.0.0.1")).isPositive();
    }

    @Test
    @DisplayName("login ausente ou enorme não quebra e conta na mesma chave")
    void loginAusenteOuEnorme() {
        ControleDeTentativas c = controle();
        falhar(c, null, "10.0.0.1", 5);
        falhar(c, "x".repeat(10_000), "10.0.0.2", 5);

        assertThat(c.bloqueadoPor(null, "10.0.0.1")).isPositive();
        assertThat(c.bloqueadoPor("x".repeat(10_000), "10.0.0.2")).isPositive();
    }

    @Test
    @DisplayName("o pedido de senha tem limite só por IP, separado do login")
    void pedidoDeSenhaTemLimiteProprio() {
        ControleDeTentativas c = controle();
        for (int i = 0; i < 5; i++) {
            c.registrarPedidoDeSenha("10.0.0.1");
        }

        assertThat(c.pedidoDeSenhaBloqueadoPor("10.0.0.1")).isPositive();
        assertThat(c.pedidoDeSenhaBloqueadoPor("10.0.0.2")).isZero();
        assertThat(c.bloqueadoPor("qualquer", "10.0.0.1")).isZero();
    }

    @Test
    @DisplayName("falhas de login não esgotam o pedido de senha do mesmo IP")
    void falhasDeLoginNaoContamNoPedido() {
        ControleDeTentativas c = controle();
        for (int i = 0; i < 25; i++) {
            c.registrarFalha("conta" + i, "10.0.0.1");
        }

        assertThat(c.bloqueadoPor("outra", "10.0.0.1")).isPositive();
        assertThat(c.pedidoDeSenhaBloqueadoPor("10.0.0.1")).isZero();
    }
}
