package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.dominio.DiasDoFuncionario;
import com.app.registro_ponto.dominio.PadraoDeJornada;
import com.app.registro_ponto.modelo.FeriasPeriodo;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
    private final FeriasServico ferias;

    public JornadaServico(
            JornadaFuncionarioRepositorio jornadas,
            CalendarioServico calendario,
            Clock relogio,
            FeriasServico ferias) {
        this.jornadas = jornadas;
        this.calendario = calendario;
        this.relogio = relogio;
        this.ferias = ferias;
    }

    /** Primeiro dia de trabalho e feriados do funcionário no período. */
    @Transactional(readOnly = true)
    public DiasDoFuncionario diasDe(Funcionario f, LocalDate inicio, LocalDate fim) {
        List<FeriasPeriodo> periodos =
                ferias.noPeriodo(List.of(f.getId()), inicio, fim)
                        .getOrDefault(f.getId(), List.of());
        return new DiasDoFuncionario(
                primeiroDiaDeTrabalhoDe(f),
                calendario.feriadosDe(estabelecimentoDe(f), inicio, fim),
                dia -> periodos.stream().anyMatch(p -> p.contem(dia)));
    }

    /** Os dias de vários funcionários, com uma consulta de feriados só. */
    @Transactional(readOnly = true)
    public Map<Long, DiasDoFuncionario> diasDe(
            Collection<Funcionario> funcionarios, LocalDate inicio, LocalDate fim) {
        Map<Long, Predicate<LocalDate>> porEstabelecimento =
                calendario.feriadosDe(
                        funcionarios.stream().map(JornadaServico::estabelecimentoDe).toList(),
                        inicio,
                        fim);
        Map<Long, List<FeriasPeriodo>> periodos =
                ferias.noPeriodo(
                        funcionarios.stream().map(Funcionario::getId).toList(), inicio, fim);
        Map<Long, DiasDoFuncionario> porFuncionario = new HashMap<>();
        funcionarios.forEach(f ->
                porFuncionario.put(
                        f.getId(),
                        new DiasDoFuncionario(
                                primeiroDiaDeTrabalhoDe(f),
                                porEstabelecimento.get(estabelecimentoDe(f)),
                                dia ->
                                        periodos.getOrDefault(f.getId(), List.of()).stream()
                                                .anyMatch(p -> p.contem(dia)))));
        return porFuncionario;
    }

    @Transactional(readOnly = true)
    public Optional<LocalDate> feriasAte(Long funcionarioId, LocalDate dia) {
        return ferias.ateQuando(funcionarioId, dia);
    }

    /** Os dias do período em que há jornada esperada para o funcionário. */
    @Transactional(readOnly = true)
    public Predicate<LocalDate> diasDeTrabalho(Funcionario f, LocalDate inicio, LocalDate fim) {
        List<Vigencia> vigencias = vigenciasDe(f);
        DiasDoFuncionario dias = diasDe(f, inicio, fim);
        return dia -> CalculoDaJornada.horasNoDia(vigencias, dia, dias) > 0;
    }

    /**
     * Os dias do período em que uma jornada de {@code minutos} passa do que o padrão em ciclo
     * espera. Quem não tem padrão não tem nenhum. n é o período de uma declaração (até 31 dias).
     */
    @Transactional(readOnly = true)
    public Set<LocalDate> diasEmQueExcedeOPadrao(
            Funcionario f, LocalDate inicio, LocalDate fim, long minutos) {
        List<Vigencia> vigencias = vigenciasDe(f);
        if (vigencias.stream().allMatch(v -> v.padrao() == null)) {
            return Set.of();
        }
        DiasDoFuncionario dias = diasDe(f, inicio, fim);
        return inicio.datesUntil(fim.plusDays(1))
                .filter(dia ->
                        CalculoDaJornada.vigenciaEm(vigencias, dia)
                                .map(Vigencia::padrao)
                                .isPresent())
                .filter(dia ->
                        minutos
                                > Math.round(
                                        CalculoDaJornada.horasNoDia(vigencias, dia, dias) * 60))
                .collect(Collectors.toSet());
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

    /**
     * Horas esperadas de {@code inicio} a {@code fim}, as duas datas inclusive. O laço percorre os
     * dias do período (n até alguns milhares, do primeiro ponto até hoje) vezes as vigências do
     * funcionário (poucas).
     */
    public double horasEsperadas(
            List<Vigencia> vigencias, LocalDate inicio, LocalDate fim, DiasDoFuncionario dias) {
        return CalculoDaJornada.horasEsperadas(vigencias, inicio, fim, dias);
    }

    @Transactional(readOnly = true)
    public double horasEsperadas(Funcionario f, LocalDate inicio, LocalDate fim) {
        return horasEsperadas(vigenciasDe(f), inicio, fim, diasDe(f, inicio, fim));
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

    /** O padrão que vale hoje, ou {@code null}. */
    public PadraoDeJornada padraoDeHoje(List<Vigencia> vigencias) {
        return CalculoDaJornada.vigenciaEm(vigencias, LocalDate.now(relogio))
                .map(Vigencia::padrao)
                .orElse(null);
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

    /** O que um pedido de alteração muda na jornada, já conferido. */
    public record NovaJornada(BigDecimal carga, PadraoDeJornada padrao, LocalDate desde) {}

    /**
     * A carga semanal de quem tem padrão é a média do ciclo. Uma carga informada junto precisa
     * bater com ela.
     */
    public static BigDecimal cargaDoPadrao(BigDecimal informada, PadraoDeJornada padrao) {
        BigDecimal media = padrao.cargaSemanalMedia();
        validarCarga(media);
        if (informada != null && informada.compareTo(media) != 0) {
            throw new IllegalArgumentException(
                    "A carga informada não bate com a do padrão, que é de %s horas por semana."
                            .formatted(CalculoDaJornada.paraResposta(media).toPlainString()));
        }
        return media;
    }

    /**
     * Confere o pedido antes de qualquer alteração no cadastro. Vazio se a jornada não muda. Trocar
     * só a carga de quem tem padrão é recusado, para ele não sumir sem ninguém perceber.
     */
    @Transactional(readOnly = true)
    public Optional<NovaJornada> validarNovaJornada(
            Funcionario f,
            BigDecimal carga,
            PadraoDeJornada padrao,
            boolean removerPadrao,
            LocalDate desde) {
        if (removerPadrao && padrao != null) {
            throw new IllegalArgumentException(
                    "Envie o padrão de jornada ou peça para removê-lo, não os dois.");
        }
        if (removerPadrao && carga == null) {
            throw new IllegalArgumentException("Para remover o padrão, informe a carga semanal.");
        }
        if (padrao != null) {
            BigDecimal media = cargaDoPadrao(carga, padrao);
            return Optional.of(new NovaJornada(media, padrao, validarNovaCarga(media, desde)));
        }
        if (carga == null) {
            return Optional.empty();
        }
        LocalDate efetiva = validarNovaCarga(carga, desde);
        Optional<Vigencia> atual = CalculoDaJornada.vigenciaEm(vigenciasDe(f), efetiva);
        if (!removerPadrao && atual.map(Vigencia::padrao).isPresent()) {
            if (atual.get().cargaSemanal().compareTo(carga) == 0) {
                return Optional.empty();
            }
            throw new IllegalArgumentException(
                    "Este funcionário tem padrão de jornada. Para definir só a carga, remova o padrão.");
        }
        return Optional.of(new NovaJornada(carga, null, efetiva));
    }

    /** A jornada do cadastro de um funcionário novo, vigente desde sempre. */
    @Transactional
    public void registrarInicial(
            Funcionario f, BigDecimal carga, PadraoDeJornada padrao, String quem) {
        validarCarga(carga);
        JornadaFuncionario inicial =
                new JornadaFuncionario(
                        f.getId(),
                        carga,
                        CalculoDaJornada.DESDE_SEMPRE,
                        Instant.now(relogio),
                        quem);
        inicial.definirPadrao(padrao);
        jornadas.save(inicial);
    }

    /**
     * Nova jornada a partir de {@code desde}, que precisa ser hoje ou depois: vale daqui para
     * frente e o passado não é recalculado. Duas mudanças para a mesma data: vale a última. A mesma
     * jornada que já vale na data não gera vigência nova (salvar o formulário sem mexer nela não
     * enche o histórico).
     */
    @Transactional
    public void registrarNovaJornada(Funcionario f, NovaJornada nova, String quem) {
        LocalDate efetiva = validarNovaCarga(nova.carga(), nova.desde());
        List<Vigencia> vigencias = vigenciasDe(f);
        boolean jaVale =
                CalculoDaJornada.vigenciaEm(vigencias, efetiva)
                        .filter(v ->
                                v.cargaSemanal().compareTo(nova.carga()) == 0
                                        && Objects.equals(v.padrao(), nova.padrao()))
                        .isPresent();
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
                        vigencia -> aplicar(vigencia, nova, agora, quem),
                        () -> {
                            JornadaFuncionario criada =
                                    new JornadaFuncionario(
                                            f.getId(), nova.carga(), efetiva, agora, quem);
                            criada.definirPadrao(nova.padrao());
                            jornadas.save(criada);
                        });
    }

    private static void aplicar(
            JornadaFuncionario vigencia, NovaJornada nova, Instant agora, String quem) {
        vigencia.corrigirCarga(nova.carga(), agora, quem);
        vigencia.definirPadrao(nova.padrao());
    }

    private static Vigencia paraVigencia(JornadaFuncionario j) {
        return new Vigencia(j.getVigenteDesde(), j.getCargaHorariaSemanal(), j.getPadrao());
    }
}
