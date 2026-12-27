package com.app.registro_ponto.dominio;

import java.time.LocalDate;
import java.util.function.Predicate;

/** O que o calendário e o cadastro dizem sobre os dias de um funcionário, sem a jornada. */
public record DiasDoFuncionario(
        LocalDate primeiroDia, Predicate<LocalDate> ehFeriado, Predicate<LocalDate> emFerias) {
    public DiasDoFuncionario(LocalDate primeiroDia, Predicate<LocalDate> ehFeriado) {
        this(primeiroDia, ehFeriado, dia -> false);
    }
}
