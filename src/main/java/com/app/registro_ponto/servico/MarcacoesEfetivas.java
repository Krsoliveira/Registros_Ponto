package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.repositorio.DesconsideracaoMarcacaoRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O único lugar que junta as marcações originais do REP com as que o funcionário incluiu depois.
 * Todo cálculo de horas (banco de horas, dashboard, resumo, pendências) passa por aqui, para a
 * regra não se espalhar. Sem nenhuma inclusão, o resultado é exatamente o das marcações originais.
 *
 * <p>Na mesma hora, a marcação original vem antes da incluída. A origem nunca se perde: cada item
 * diz, em {@link Marcacao#incluida()}, de onde veio. O que o RH desconsiderou não conta (ADR-0010).
 */
@Service
public class MarcacoesEfetivas {

    private static final Comparator<Marcacao> POR_HORA =
            Comparator.comparing(Marcacao::getHoraMarcacao).thenComparing(Marcacao::incluida);

    private final RegistroPontoRepositorio registros;
    private final TratamentoMarcacaoRepositorio tratamentos;

    private final DesconsideracaoMarcacaoRepositorio desconsideracoes;

    public MarcacoesEfetivas(
            RegistroPontoRepositorio registros,
            TratamentoMarcacaoRepositorio tratamentos,
            DesconsideracaoMarcacaoRepositorio desconsideracoes) {
        this.registros = registros;
        this.tratamentos = tratamentos;
        this.desconsideracoes = desconsideracoes;
    }

    /** As marcações de um funcionário no período, em ordem de hora, originais e incluídas. */
    @Transactional(readOnly = true)
    public List<Marcacao> doFuncionario(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim) {
        return juntar(
                registros.findEfetivasDoFuncionario(funcionarioId, inicio, fim),
                tratamentos.findEfetivasDoFuncionario(funcionarioId, inicio, fim));
    }

    /** As marcações de todos os funcionários no período (painel do administrador). */
    @Transactional(readOnly = true)
    public List<Marcacao> detodos(LocalDateTime desde, LocalDateTime ate) {
        return juntar(
                registros.findEfetivasDeTodos(desde, ate),
                tratamentos.findEfetivasDeTodos(desde, ate));
    }

    /** Uma marcação que o RH desconsiderou, com o motivo: só para exibição. */
    public record Desconsiderada(Marcacao marcacao, String motivo) {}

    /**
     * As marcações do período que o RH desconsiderou, com o motivo, para o relatório mostrá-las
     * riscadas. Nunca entram no cálculo: quem calcula usa {@link #doFuncionario}.
     */
    @Transactional(readOnly = true)
    public List<Desconsiderada> desconsideradasDoFuncionario(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim) {
        List<RegistroPonto> originais =
                registros.findDesconsideradasDoFuncionario(funcionarioId, inicio, fim);
        List<TratamentoMarcacao> incluidas =
                tratamentos.findDesconsideradasDoFuncionario(funcionarioId, inicio, fim);
        Map<Long, String> motivosDasOriginais =
                motivosDeRegistros(originais.stream().map(RegistroPonto::getId).toList());
        Map<Long, String> motivosDasIncluidas =
                motivosDeInclusoes(incluidas.stream().map(TratamentoMarcacao::getId).toList());
        List<Desconsiderada> todas = new ArrayList<>();
        originais.forEach(
                r -> todas.add(new Desconsiderada(r, motivosDasOriginais.get(r.getId()))));
        incluidas.forEach(
                t -> todas.add(new Desconsiderada(t, motivosDasIncluidas.get(t.getId()))));
        return todas;
    }

    /** O motivo da desconsideração de cada marcação original dada, numa consulta só. */
    @Transactional(readOnly = true)
    public Map<Long, String> motivosDeRegistros(Collection<Long> registroIds) {
        if (registroIds.isEmpty()) {
            return Map.of();
        }
        return desconsideracoes.findByRegistroPontoIdIn(registroIds).stream()
                .collect(Collectors.toMap(d -> d.getRegistroPontoId(), d -> d.getMotivo()));
    }

    /** O motivo da desconsideração de cada inclusão dada, numa consulta só. */
    @Transactional(readOnly = true)
    public Map<Long, String> motivosDeInclusoes(Collection<Long> tratamentoIds) {
        if (tratamentoIds.isEmpty()) {
            return Map.of();
        }
        return desconsideracoes.findByTratamentoIdIn(tratamentoIds).stream()
                .collect(Collectors.toMap(d -> d.getTratamentoId(), d -> d.getMotivo()));
    }

    /**
     * O dia da primeira marcação que o funcionário registrou, mesmo que desconsiderada depois: ele
     * já trabalhava ali, e é desde então que se espera trabalho (#203).
     */
    @Transactional(readOnly = true)
    public Optional<LocalDate> primeiroDiaRegistrado(Long funcionarioId) {
        return Stream.concat(
                        registros
                                .findFirstByFuncionarioIdOrderByHoraMarcacaoAsc(funcionarioId)
                                .stream(),
                        tratamentos
                                .findFirstByFuncionarioIdOrderByHoraDeclaradaAsc(funcionarioId)
                                .stream())
                .map(m -> m.getHoraMarcacao().toLocalDate())
                .min(Comparator.naturalOrder());
    }

    /** Os dias do período em que o RH desconsiderou alguma marcação do funcionário. */
    @Transactional(readOnly = true)
    public Set<LocalDate> diasTratados(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim) {
        return Stream.concat(
                        desconsideracoes
                                .horasDeRegistrosDesconsiderados(funcionarioId, inicio, fim)
                                .stream(),
                        desconsideracoes
                                .horasDeInclusoesDesconsideradas(funcionarioId, inicio, fim)
                                .stream())
                .map(LocalDateTime::toLocalDate)
                .collect(Collectors.toSet());
    }

    /** Junta originais já carregadas com as inclusões, sem mexer nas listas de entrada. */
    static List<Marcacao> juntar(
            List<? extends Marcacao> originais, List<? extends Marcacao> incluidas) {
        List<Marcacao> todas = new ArrayList<>(originais.size() + incluidas.size());
        todas.addAll(originais);
        todas.addAll(incluidas);
        todas.sort(POR_HORA);
        return todas;
    }
}
