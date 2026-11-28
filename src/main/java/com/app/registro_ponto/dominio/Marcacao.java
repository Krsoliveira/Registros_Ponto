package com.app.registro_ponto.dominio;

import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.time.LocalDateTime;

/**
 * O que o cálculo de horas precisa de uma marcação, venha ela do REP (a marcação original) ou de
 * uma inclusão feita pelo funcionário para o que esqueceu. A conta é a mesma; só a origem muda, e a
 * origem nunca se esconde: {@link #incluida()} diz qual é.
 */
public interface Marcacao {

    LocalDateTime getHoraMarcacao();

    TipoMarcacao getTipoMarcacao();

    /** Não é um getter de propósito: o Spring Data leria isso como atributo nas consultas. */
    Long idDoFuncionario();

    /** Verdadeiro para o que o funcionário incluiu depois; falso para a marcação original. */
    default boolean incluida() {
        return false;
    }
}
