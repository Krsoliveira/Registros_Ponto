package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.modelo.Feriado;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Os feriados de um estabelecimento (#148): os nacionais e os cadastrados para ele. Quais dias são
 * de trabalho quem diz é a jornada do funcionário (ADR-0013).
 */
@Service
public class CalendarioServico {

    /**
     * Uma data do calendário: nacional (calculada, sem id) ou cadastrada para o estabelecimento.
     */
    public record DataDoCalendario(
            Long id, LocalDate data, String nome, Tipo tipo, boolean nacional) {}

    private final FeriadoRepositorio feriados;

    public CalendarioServico(FeriadoRepositorio feriados) {
        this.feriados = feriados;
    }

    /** Feriados e facultativos do período (as duas datas inclusive), em ordem de data. */
    @Transactional(readOnly = true)
    public List<DataDoCalendario> datasNoPeriodo(
            Long estabelecimentoId, LocalDate inicio, LocalDate fim) {
        List<DataDoCalendario> datas = new ArrayList<>(nacionaisNoPeriodo(inicio, fim));
        if (estabelecimentoId != null) {
            feriados.ativosNoPeriodo(estabelecimentoId, inicio, fim).stream()
                    .map(CalendarioServico::paraData)
                    .forEach(datas::add);
        }
        datas.sort(Comparator.comparing(DataDoCalendario::data));
        return datas;
    }

    /** Se a data é feriado no estabelecimento (sem estabelecimento, só os nacionais contam). */
    @Transactional(readOnly = true)
    public Predicate<LocalDate> feriadosDe(
            Long estabelecimentoId, LocalDate inicio, LocalDate fim) {
        return ehFeriado(datasNoPeriodo(estabelecimentoId, inicio, fim));
    }

    /**
     * Os feriados de vários estabelecimentos numa consulta só. A chave nula (funcionário sem
     * estabelecimento) usa só os nacionais.
     */
    @Transactional(readOnly = true)
    public Map<Long, Predicate<LocalDate>> feriadosDe(
            Collection<Long> estabelecimentoIds, LocalDate inicio, LocalDate fim) {
        List<DataDoCalendario> nacionais = nacionaisNoPeriodo(inicio, fim);
        List<Long> ids = estabelecimentoIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<Long, List<Feriado>> porEstabelecimento =
                ids.isEmpty()
                        ? Map.of()
                        : feriados.ativosNoPeriodo(ids, inicio, fim).stream()
                                .collect(Collectors.groupingBy(Feriado::getEstabelecimentoId));
        Map<Long, Predicate<LocalDate>> resultado = new HashMap<>();
        resultado.put(null, ehFeriado(nacionais));
        for (Long id : ids) {
            List<DataDoCalendario> datas = new ArrayList<>(nacionais);
            porEstabelecimento.getOrDefault(id, List.of()).stream()
                    .map(CalendarioServico::paraData)
                    .forEach(datas::add);
            resultado.put(id, ehFeriado(datas));
        }
        return resultado;
    }

    /** Ponto facultativo não é feriado: não muda o esperado, só aparece como aviso. */
    private static Predicate<LocalDate> ehFeriado(List<DataDoCalendario> datas) {
        Set<LocalDate> feriadosDoPeriodo =
                datas.stream()
                        .filter(d -> d.tipo() == Tipo.FERIADO)
                        .map(DataDoCalendario::data)
                        .collect(Collectors.toSet());
        return feriadosDoPeriodo::contains;
    }

    private static List<DataDoCalendario> nacionaisNoPeriodo(LocalDate inicio, LocalDate fim) {
        return IntStream.rangeClosed(inicio.getYear(), fim.getYear())
                .boxed()
                .flatMap(ano -> CalendarioNacional.doAno(ano).stream())
                .filter(d -> !d.data().isBefore(inicio) && !d.data().isAfter(fim))
                .map(d -> new DataDoCalendario(null, d.data(), d.nome(), d.tipo(), true))
                .toList();
    }

    private static DataDoCalendario paraData(Feriado f) {
        return new DataDoCalendario(f.getId(), f.getData(), f.getNome(), f.getTipo(), false);
    }
}
