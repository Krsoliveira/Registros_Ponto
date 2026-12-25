package com.app.registro_ponto.seguranca;

import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Três limites de falhas de login, todos em memória:
 *
 * <ul>
 *   <li>por IP: barra quem varre muitas contas;
 *   <li>por login e IP: barra a adivinhação da senha de uma conta, sem deixar um atacante trancar a
 *       conta de outra pessoa a partir de outro IP;
 *   <li>por login: barra o ataque distribuído por vários IPs.
 * </ul>
 *
 * O login digitado entra na chave mesmo quando a conta não existe, para a resposta ser igual nos
 * dois casos. O IP é o do socket ({@code getRemoteAddr}); cabeçalho do cliente nunca é confiado.
 */
@Component
public class ControleDeTentativasEmMemoria implements ControleDeTentativas {

    private static final int TAMANHO_MAXIMO_DA_CHAVE = 100;

    private final LimitadorDeFalhas porIp;
    private final LimitadorDeFalhas porLoginEIp;
    private final LimitadorDeFalhas porLogin;
    private final LimitadorDeFalhas pedidosDeSenhaPorIp;

    public ControleDeTentativasEmMemoria(
            Clock relogio,
            @Value("${app.login.por-ip.limite:20}") int limitePorIp,
            @Value("${app.login.por-ip.janela:PT15M}") Duration janelaPorIp,
            @Value("${app.login.por-login-e-ip.limite:5}") int limitePorLoginEIp,
            @Value("${app.login.por-login-e-ip.janela:PT15M}") Duration janelaPorLoginEIp,
            @Value("${app.login.por-login.limite:30}") int limitePorLogin,
            @Value("${app.login.por-login.janela:PT1H}") Duration janelaPorLogin,
            @Value("${app.esqueci-senha.por-ip.limite:5}") int limitePedidoDeSenha,
            @Value("${app.esqueci-senha.por-ip.janela:PT1H}") Duration janelaPedidoDeSenha,
            @Value("${app.login.teto-de-chaves:10000}") int tetoDeChaves) {
        this.porIp = new LimitadorDeFalhas(limitePorIp, janelaPorIp, tetoDeChaves, relogio);
        this.porLoginEIp =
                new LimitadorDeFalhas(limitePorLoginEIp, janelaPorLoginEIp, tetoDeChaves, relogio);
        this.porLogin =
                new LimitadorDeFalhas(limitePorLogin, janelaPorLogin, tetoDeChaves, relogio);
        this.pedidosDeSenhaPorIp =
                new LimitadorDeFalhas(
                        limitePedidoDeSenha, janelaPedidoDeSenha, tetoDeChaves, relogio);
    }

    @Override
    public Duration bloqueadoPor(String login, String ip) {
        String l = normalizar(login);
        String i = normalizar(ip);
        return maior(
                porIp.esperaRestante(i),
                porLoginEIp.esperaRestante(l + "|" + i),
                porLogin.esperaRestante(l));
    }

    @Override
    public void registrarFalha(String login, String ip) {
        String l = normalizar(login);
        String i = normalizar(ip);
        if (porIp.registrar(i)) {
            EventosDeSeguranca.loginBloqueado("ip", i);
        }
        if (porLoginEIp.registrar(l + "|" + i)) {
            EventosDeSeguranca.loginBloqueado("conta-e-ip", i);
        }
        if (porLogin.registrar(l)) {
            EventosDeSeguranca.loginBloqueado("conta", null);
        }
    }

    @Override
    public void registrarSucesso(String login, String ip) {
        porLoginEIp.limpar(normalizar(login) + "|" + normalizar(ip));
    }

    @Override
    public Duration pedidoDeSenhaBloqueadoPor(String ip) {
        return pedidosDeSenhaPorIp.esperaRestante(normalizar(ip));
    }

    @Override
    public void registrarPedidoDeSenha(String ip) {
        pedidosDeSenhaPorIp.registrar(normalizar(ip));
    }

    private static String normalizar(String valor) {
        if (valor == null) {
            return "";
        }
        String limpo = valor.trim().toLowerCase(Locale.ROOT);
        return limpo.length() > TAMANHO_MAXIMO_DA_CHAVE
                ? limpo.substring(0, TAMANHO_MAXIMO_DA_CHAVE)
                : limpo;
    }

    private static Duration maior(Duration a, Duration b, Duration c) {
        return a.compareTo(b) >= 0 ? (a.compareTo(c) >= 0 ? a : c) : (b.compareTo(c) >= 0 ? b : c);
    }
}
