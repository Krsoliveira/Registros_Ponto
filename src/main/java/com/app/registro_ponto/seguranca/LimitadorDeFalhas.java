package com.app.registro_ponto.seguranca;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Conta falhas por chave em uma janela de tempo, na memória. Cada chave guarda no máximo {@code
 * limite} instantes, e o número de chaves tem teto: dado vindo do cliente (login, IP) nunca faz a
 * memória crescer sem fim. Ao passar do teto, descarta primeiro as chaves já expiradas e depois as
 * menos recentes.
 */
public class LimitadorDeFalhas {

    private final int limite;
    private final Duration janela;
    private final int tetoDeChaves;
    private final Clock relogio;
    private final Map<String, Deque<Instant>> falhas = new LinkedHashMap<>();

    public LimitadorDeFalhas(int limite, Duration janela, int tetoDeChaves, Clock relogio) {
        this.limite = limite;
        this.janela = janela;
        this.tetoDeChaves = tetoDeChaves;
        this.relogio = relogio;
    }

    /**
     * Quanto falta para a chave voltar a poder tentar; {@link Duration#ZERO} se não está bloqueada.
     */
    public synchronized Duration esperaRestante(String chave) {
        Deque<Instant> instantes = falhas.get(chave);
        if (instantes == null) {
            return Duration.ZERO;
        }
        Instant agora = relogio.instant();
        descartarExpirados(instantes, agora);
        if (instantes.size() < limite) {
            return Duration.ZERO;
        }
        return Duration.between(agora, instantes.peekFirst().plus(janela));
    }

    /** Registra uma falha; devolve true se com ela a chave acabou de atingir o limite. */
    public synchronized boolean registrar(String chave) {
        Instant agora = relogio.instant();
        Deque<Instant> instantes = falhas.remove(chave);
        if (instantes == null) {
            instantes = new ArrayDeque<>();
        }
        descartarExpirados(instantes, agora);
        if (instantes.size() >= limite) {
            instantes.pollFirst();
        }
        instantes.addLast(agora);
        falhas.put(chave, instantes);
        aparar(agora);
        return instantes.size() == limite;
    }

    public synchronized void limpar(String chave) {
        falhas.remove(chave);
    }

    public synchronized int quantidadeDeChaves() {
        return falhas.size();
    }

    private void descartarExpirados(Deque<Instant> instantes, Instant agora) {
        Instant corte = agora.minus(janela);
        while (!instantes.isEmpty() && !instantes.peekFirst().isAfter(corte)) {
            instantes.pollFirst();
        }
    }

    private void aparar(Instant agora) {
        if (falhas.size() <= tetoDeChaves) {
            return;
        }
        Iterator<Map.Entry<String, Deque<Instant>>> it = falhas.entrySet().iterator();
        while (it.hasNext() && falhas.size() > tetoDeChaves) {
            Deque<Instant> instantes = it.next().getValue();
            descartarExpirados(instantes, agora);
            if (instantes.isEmpty()) {
                it.remove();
            }
        }
        it = falhas.entrySet().iterator();
        while (it.hasNext() && falhas.size() > tetoDeChaves) {
            it.next();
            it.remove();
        }
    }
}
