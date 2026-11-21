package com.app.registro_ponto.servico;

import com.app.registro_ponto.modelo.EventoArp;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.EventoArpRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trilha imutável de eventos (RN-06). O evento entra na MESMA transação da operação que o motivou
 * ({@link Propagation#MANDATORY}): se a gravação falhar, a operação inteira falha, e o que foi lido
 * não sai. Sem transação aberta, registrar é erro de programação e falha na hora.
 */
@Service
public class TrilhaServico {

    static final int TAMANHO_MAXIMO_DO_DETALHE = 500;
    private static final int SEGUNDOS_POR_MINUTO = 60;

    private final EventoArpRepositorio eventos;
    private final Clock relogio;

    public TrilhaServico(EventoArpRepositorio eventos, Clock relogio) {
        this.eventos = eventos;
        this.relogio = relogio;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public EventoArp registrar(TipoEvento tipo, Usuario ator, Funcionario afetado, String detalhe) {
        Objects.requireNonNull(tipo, "tipo do evento");
        Objects.requireNonNull(ator, "responsável pelo evento");
        if (detalhe == null || detalhe.isBlank()) {
            throw new IllegalArgumentException("Detalhe do evento é obrigatório.");
        }
        if (detalhe.length() > TAMANHO_MAXIMO_DO_DETALHE) {
            throw new IllegalArgumentException("Detalhe do evento longo demais.");
        }
        Instant agora = Instant.now(relogio);
        short fusoMinutos =
                (short)
                        (relogio.getZone().getRules().getOffset(agora).getTotalSeconds()
                                / SEGUNDOS_POR_MINUTO);
        return eventos.save(new EventoArp(tipo, agora, fusoMinutos, ator, afetado, detalhe));
    }
}
