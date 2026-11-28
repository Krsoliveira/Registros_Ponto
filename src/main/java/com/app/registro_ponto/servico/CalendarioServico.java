package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.modelo.Feriado;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
 * Quais dias são de trabalho para um estabelecimento (#148): segunda a sexta, menos os feriados
 * nacionais e os cadastrados para ele. Ponto facultativo não tira o dia (só aparece como aviso).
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

    /** Dia de trabalho no estabelecimento (sem estabelecimento, só os nacionais contam). */
    @Transactional(readOnly = true)
    public Predicate<LocalDate> diasDeTrabalho(
            Long estabelecimentoId, LocalDate inicio, LocalDate fim) {
        return diasDeTrabalho(diasSemTrabalho(datasNoPeriodo(estabelecimentoId, inicio, fim)));
    }

    /**
     * Os dias de trabalho de vários estabelecimentos numa consulta só. A chave nula (funcionário
     * sem estabelecimento) usa só os nacionais.
     */
    @Transactional(readOnly = true)
    public Map<Long, Predicate<LocalDate>> diasDeTrabalho(
            Collection<Long> estabelecimentoIds, LocalDate inicio, LocalDate fim) {
        List<DataDoCalendario> nacionais = nacionaisNoPeriodo(inicio, fim);
        List<Long> ids = estabelecimentoIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<Long, List<Feriado>> porEstabelecimento =
                ids.isEmpty()
                        ? Map.of()
                        : feriados.ativosNoPeriodo(ids, inicio, fim).stream()
                                .collect(Collectors.groupingBy(Feriado::getEstabelecimentoId));
        Map<Long, Predicate<LocalDate>> resultado = new HashMap<>();
        resultado.put(null, diasDeTrabalho(diasSemTrabalho(nacionais)));
        for (Long id : ids) {
            List<DataDoCalendario> datas = new ArrayList<>(nacionais);
            porEstabelecimento.getOrDefault(id, List.of()).stream()
                    .map(CalendarioServico::paraData)
                    .forEach(datas::add);
            resultado.put(id, diasDeTrabalho(diasSemTrabalho(datas)));
        }
        return resultado;
    }

    private static Predicate<LocalDate> diasDeTrabalho(Set<LocalDate> semTrabalho) {
        return dia -> ehSegundaASexta(dia) && !semTrabalho.contains(dia);
    }

    private static boolean ehSegundaASexta(LocalDate dia) {
        DayOfWeek semana = dia.getDayOfWeek();
        return semana != DayOfWeek.SATURDAY && semana != DayOfWeek.SUNDAY;
    }

    private static Set<LocalDate> diasSemTrabalho(List<DataDoCalendario> datas) {
        Set<LocalDate> dias = new HashSet<>();
        datas.stream().filter(d -> d.tipo() == Tipo.FERIADO).forEach(d -> dias.add(d.data()));
        return dias;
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
