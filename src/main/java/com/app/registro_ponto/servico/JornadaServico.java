package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.JornadaFuncionario;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carga horária com vigência (#147) e o esperado de trabalho num período. É o único lugar que diz
 * quanto se espera de cada funcionário: banco de horas, resumo e painel passam por aqui.
 */
@Service
public class JornadaServico {

    public static final BigDecimal CARGA_MINIMA = BigDecimal.ONE;
    public static final BigDecimal CARGA_MAXIMA = BigDecimal.valueOf(60);

    /** Casas decimais aceitas na carga semanal (42,5 = 42h30; 37,75 = 37h45). */
    public static final int CASAS_DECIMAIS_DA_CARGA = 2;

    private final JornadaFuncionarioRepositorio jornadas;
    private final CalendarioServico calendario;
    private final Clock relogio;

    public JornadaServico(
            JornadaFuncionarioRepositorio jornadas, CalendarioServico calendario, Clock relogio) {
        this.jornadas = jornadas;
        this.calendario = calendario;
        this.relogio = relogio;
    }

    /**
     * Dias de trabalho do funcionário no período: segunda a sexta, menos os feriados nacionais e os
     * do estabelecimento dele (#148), e só a partir do primeiro dia de trabalho dele.
     */
    @Transactional(readOnly = true)
    public Predicate<LocalDate> diasDeTrabalho(Funcionario f, LocalDate inicio, LocalDate fim) {
        return aPartirDoPrimeiroDia(
                f, calendario.diasDeTrabalho(estabelecimentoDe(f), inicio, fim));
    }

    /** Os dias de trabalho de vários funcionários, com uma consulta de feriados só. */
    @Transactional(readOnly = true)
    public Map<Long, Predicate<LocalDate>> diasDeTrabalho(
            Collection<Funcionario> funcionarios, LocalDate inicio, LocalDate fim) {
        Map<Long, Predicate<LocalDate>> porEstabelecimento =
                calendario.diasDeTrabalho(
                        funcionarios.stream().map(JornadaServico::estabelecimentoDe).toList(),
                        inicio,
                        fim);
        Map<Long, Predicate<LocalDate>> porFuncionario = new HashMap<>();
        funcionarios.forEach(f ->
                porFuncionario.put(
                        f.getId(),
                        aPartirDoPrimeiroDia(f, porEstabelecimento.get(estabelecimentoDe(f)))));
        return porFuncionario;
    }

    /** Feriados e facultativos do período para o estabelecimento do funcionário. */
    @Transactional(readOnly = true)
    public List<CalendarioServico.DataDoCalendario> feriadosDoPeriodo(
            Funcionario f, LocalDate inicio, LocalDate fim) {
        return calendario.datasNoPeriodo(estabelecimentoDe(f), inicio, fim);
    }

    /** Id do estabelecimento sem carregar a entidade (o proxy do Hibernate já tem o id). */
    public static Long estabelecimentoDe(Funcionario f) {
        return f.getEstabelecimento() == null ? null : f.getEstabelecimento().getId();
    }

    @Transactional(readOnly = true)
    public List<Vigencia> vigenciasDe(Funcionario f) {
        List<Vigencia> vigencias =
                jornadas.findByFuncionarioIdOrderByVigenteDesdeAsc(f.getId()).stream()
                        .map(JornadaServico::paraVigencia)
                        .toList();
        // Sem nenhuma vigência gravada (não deveria acontecer depois da V14): a carga do cadastro
        // vale desde sempre, para o cálculo nunca cair a zero em silêncio.
        return vigencias.isEmpty()
                ? List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, f.getCargaHorariaSemanal()))
                : vigencias;
    }

    /** As vigências de vários funcionários numa consulta só. */
    @Transactional(readOnly = true)
    public Map<Long, List<Vigencia>> vigenciasDe(Collection<Funcionario> funcionarios) {
        Map<Long, List<Vigencia>> porFuncionario =
                jornadas
                        .findByFuncionarioIdIn(
                                funcionarios.stream().map(Funcionario::getId).toList())
                        .stream()
                        .collect(
                                Collectors.groupingBy(
                                        JornadaFuncionario::getFuncionarioId,
                                        Collectors.mapping(
                                                JornadaServico::paraVigencia,
                                                Collectors.toList())));
        funcionarios.forEach(f ->
                porFuncionario.computeIfAbsent(
                        f.getId(),
                        id ->
                                List.of(
                                        new Vigencia(
                                                CalculoDaJornada.DESDE_SEMPRE,
                                                f.getCargaHorariaSemanal()))));
        return porFuncionario;
    }

    /** Horas esperadas de {@code inicio} a {@code fim}, as duas datas inclusive. */
    public double horasEsperadas(
            List<Vigencia> vigencias,
            LocalDate inicio,
            LocalDate fim,
            Predicate<LocalDate> diasDeTrabalho) {
        return CalculoDaJornada.horasEsperadas(vigencias, inicio, fim, diasDeTrabalho);
    }

    @Transactional(readOnly = true)
    public double horasEsperadas(Funcionario f, LocalDate inicio, LocalDate fim) {
        return horasEsperadas(vigenciasDe(f), inicio, fim, diasDeTrabalho(f, inicio, fim));
    }

    /**
     * Dia anterior ao primeiro dia de trabalho não tem esperado. Fica aqui, nas duas formas de
     * {@code diasDeTrabalho}, para que banco de horas, resumo e painel nunca divirjam. O custo é
     * constante por dia consultado; o laço do esperado percorre os dias do período (n até alguns
     * milhares, do primeiro ponto até hoje) vezes as vigências de carga do funcionário (poucas).
     */
    private static Predicate<LocalDate> aPartirDoPrimeiroDia(
            Funcionario f, Predicate<LocalDate> diasUteis) {
        LocalDate primeiro = primeiroDiaDeTrabalhoDe(f);
        if (!primeiro.isAfter(CalculoDaJornada.DESDE_SEMPRE)) {
            return diasUteis;
        }
        return diasUteis.and(dia -> !dia.isBefore(primeiro));
    }

    /** Data a partir da qual o esperado conta; legado sem coluna usa desde sempre. */
    public static LocalDate primeiroDiaDeTrabalhoDe(Funcionario f) {
        if (f == null || f.getPrimeiroDiaDeTrabalho() == null) {
            return CalculoDaJornada.DESDE_SEMPRE;
        }
        return f.getPrimeiroDiaDeTrabalho();
    }

    public LocalDate validarPrimeiroDia(LocalDate informado, boolean cadastroNovo) {
        LocalDate hoje = LocalDate.now(relogio);
        LocalDate efetivo = informado == null ? (cadastroNovo ? hoje : null) : informado;
        if (efetivo == null) {
            throw new IllegalArgumentException("Informe o primeiro dia de trabalho.");
        }
        if (efetivo.isAfter(hoje)) {
            throw new IllegalArgumentException(
                    "O primeiro dia de trabalho não pode ser uma data futura.");
        }
        return efetivo;
    }

    /** A carga que vale hoje (a do cadastro pode estar desatualizada se houver vigência futura). */
    public BigDecimal cargaDeHoje(List<Vigencia> vigencias) {
        return CalculoDaJornada.cargaEm(vigencias, LocalDate.now(relogio));
    }

    /** A primeira carga que começa depois de hoje, se houver uma agendada. */
    public Optional<Vigencia> proximaVigencia(List<Vigencia> vigencias) {
        LocalDate hoje = LocalDate.now(relogio);
        return vigencias.stream()
                .filter(v -> v.desde().isAfter(hoje))
                .min(Comparator.comparing(Vigencia::desde));
    }

    /**
     * Confere a nova carga antes de qualquer alteração no cadastro: entre 1 e 60 horas, com até
     * duas casas decimais, e vigente a partir de hoje ou de uma data futura (vazio = hoje). Devolve
     * a data em que passa a valer.
     */
    public LocalDate validarNovaCarga(BigDecimal carga, LocalDate desde) {
        validarCarga(carga);
        LocalDate hoje = LocalDate.now(relogio);
        LocalDate efetiva = desde == null ? hoje : desde;
        if (efetiva.isBefore(hoje)) {
            throw new IllegalArgumentException(
                    "A nova carga vale a partir de hoje ou de uma data futura; o passado não muda.");
        }
        return efetiva;
    }

    public static void validarCarga(BigDecimal carga) {
        if (carga == null
                || carga.compareTo(CARGA_MINIMA) < 0
                || carga.compareTo(CARGA_MAXIMA) > 0) {
            throw new IllegalArgumentException(
                    "Carga horária deve ser entre "
                            + CARGA_MINIMA
                            + " e "
                            + CARGA_MAXIMA
                            + " horas.");
        }
        if (carga.stripTrailingZeros().scale() > CASAS_DECIMAIS_DA_CARGA) {
            throw new IllegalArgumentException(
                    "Carga horária aceita no máximo "
                            + CASAS_DECIMAIS_DA_CARGA
                            + " casas decimais (ex.: 42,5).");
        }
    }

    /** A carga do cadastro de um funcionário novo, vigente desde sempre. */
    @Transactional
    public void registrarInicial(Funcionario f, BigDecimal carga, String quem) {
        validarCarga(carga);
        jornadas.save(
                new JornadaFuncionario(
                        f.getId(),
                        carga,
                        CalculoDaJornada.DESDE_SEMPRE,
                        Instant.now(relogio),
                        quem));
    }

    /**
     * Nova carga a partir de {@code desde}, que precisa ser hoje ou depois: mudar a carga vale
     * daqui para frente e o passado não é recalculado. Duas mudanças para a mesma data: vale a
     * última. A mesma carga que já vale na data não gera vigência nova (salvar o formulário sem
     * mexer na carga não enche o histórico).
     */
    @Transactional
    public void registrarNovaCarga(Funcionario f, BigDecimal carga, LocalDate desde, String quem) {
        LocalDate efetiva = validarNovaCarga(carga, desde);
        List<Vigencia> vigencias = vigenciasDe(f);
        boolean jaVale = CalculoDaJornada.cargaEm(vigencias, efetiva).compareTo(carga) == 0;
        boolean temVigenciaNaData = vigencias.stream().anyMatch(v -> v.desde().equals(efetiva));
        if (jaVale && !temVigenciaNaData) {
            return;
        }
        Instant agora = Instant.now(relogio);
        // Sem nenhuma vigência gravada, a carga do cadastro vira a inicial antes da nova: senão o
        // passado ficaria sem carga nenhuma.
        if (jornadas.findByFuncionarioIdOrderByVigenteDesdeAsc(f.getId()).isEmpty()) {
            jornadas.save(
                    new JornadaFuncionario(
                            f.getId(),
                            f.getCargaHorariaSemanal(),
                            CalculoDaJornada.DESDE_SEMPRE,
                            agora,
                            quem));
        }
        jornadas.findByFuncionarioIdAndVigenteDesde(f.getId(), efetiva)
                .ifPresentOrElse(
                        j -> j.corrigirCarga(carga, agora, quem),
                        () ->
                                jornadas.save(
                                        new JornadaFuncionario(
                                                f.getId(), carga, efetiva, agora, quem)));
    }

    private static Vigencia paraVigencia(JornadaFuncionario j) {
        return new Vigencia(j.getVigenteDesde(), j.getCargaHorariaSemanal());
    }
}
