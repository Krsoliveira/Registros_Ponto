package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.DiasDoFuncionario;
import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.modelo.Compensacao;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.repositorio.CompensacaoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Monta o espelho de ponto de um mês (#231), com o mesmo cálculo do banco de horas. Não decide quem
 * pode pedir: a autorização é de quem chama.
 */
@Service
public class EspelhoServico {

    private static final LocalDateTime DESDE_O_INICIO = LocalDateTime.of(2000, 1, 1, 0, 0);

    private final FuncionarioRepositorio funcionarios;
    private final MarcacoesEfetivas marcacoesEfetivas;
    private final CompensacaoRepositorio compensacoes;
    private final RegistroPontoServico registroPontoServico;
    private final JornadaServico jornadaServico;
    private final Clock relogio;

    public EspelhoServico(
            FuncionarioRepositorio funcionarios,
            MarcacoesEfetivas marcacoesEfetivas,
            CompensacaoRepositorio compensacoes,
            RegistroPontoServico registroPontoServico,
            JornadaServico jornadaServico,
            Clock relogio) {
        this.funcionarios = funcionarios;
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.compensacoes = compensacoes;
        this.registroPontoServico = registroPontoServico;
        this.jornadaServico = jornadaServico;
        this.relogio = relogio;
    }

    /** Uma única foto do banco: os dias, os totais e o saldo não podem divergir entre si. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public EspelhoMensal montar(String matricula, YearMonth mes) {
        LocalDateTime agora = LocalDateTime.now(relogio);
        YearMonth mesAtual = YearMonth.from(agora);
        if (mes.isAfter(mesAtual)) {
            throw new IllegalArgumentException("O mês ainda não começou.");
        }
        Funcionario f =
                funcionarios
                        .findByMatricula(matricula)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));

        boolean parcial = mes.equals(mesAtual);
        LocalDateTime fim = parcial ? agora : mes.atEndOfMonth().atTime(23, 59, 59, 999_999_000);
        Periodo periodo =
                new Periodo(
                        mes.atDay(1),
                        fim,
                        marcacoesEfetivas.primeiroDiaRegistrado(f.getId()),
                        jornadaServico.vigenciasDe(f),
                        jornadaServico.diasDe(f, DESDE_O_INICIO.toLocalDate(), fim.toLocalDate()));

        return new EspelhoMensal(
                identificacaoDe(f, periodo),
                mes,
                agora,
                parcial,
                diasDe(f, periodo, agora.toLocalDate()),
                totaisDe(f, periodo, parcial));
    }

    /** O mês pedido e o que vale para calcular o esperado dele. */
    private record Periodo(
            LocalDate inicio,
            LocalDateTime fim,
            Optional<LocalDate> primeiroPonto,
            List<Vigencia> vigencias,
            DiasDoFuncionario dias) {

        /** Sem ponto registrado não se espera trabalho, como no banco de horas. */
        boolean esperaTrabalhoEm(LocalDate dia) {
            return primeiroPonto.filter(primeiro -> !dia.isBefore(primeiro)).isPresent();
        }
    }

    private EspelhoMensal.Identificacao identificacaoDe(Funcionario f, Periodo periodo) {
        Estabelecimento empregador = f.getEstabelecimento();
        LocalDate ultimoDia = periodo.fim().toLocalDate();
        return new EspelhoMensal.Identificacao(
                empregador == null ? null : empregador.getNome(),
                empregador == null ? null : empregador.getDocumento(),
                f.getId(),
                f.getNome(),
                f.getMatricula(),
                f.getCpf(),
                f.getCargo() == null ? null : f.getCargo().getGrupoNome(),
                f.getPrimeiroDiaDeTrabalho(),
                f.getTurno(),
                CalculoDaJornada.cargaEm(periodo.vigencias(), ultimoDia),
                CalculoDaJornada.vigenciaEm(periodo.vigencias(), ultimoDia)
                        .map(Vigencia::padrao)
                        .orElse(null));
    }

    /** Os dias do mês até hoje (no máximo 31). */
    private List<EspelhoMensal.Dia> diasDe(Funcionario f, Periodo periodo, LocalDate hoje) {
        LocalDateTime inicio = periodo.inicio().atStartOfDay();
        List<Marcacao> efetivas = marcacoesEfetivas.doFuncionario(f.getId(), inicio, periodo.fim());
        Map<LocalDate, List<Marcacao>> porDia =
                efetivas.stream()
                        .collect(Collectors.groupingBy(m -> m.getHoraMarcacao().toLocalDate()));
        Map<LocalDate, List<EspelhoMensal.Marca>> marcas =
                marcasDe(f, efetivas, inicio, periodo.fim());
        Map<LocalDate, List<String>> avisos = avisosDe(f, efetivas, periodo, hoje);

        List<EspelhoMensal.Dia> dias = new ArrayList<>();
        periodo.inicio()
                .datesUntil(periodo.fim().toLocalDate().plusDays(1))
                .forEach(data ->
                        dias.add(
                                new EspelhoMensal.Dia(
                                        data,
                                        marcas.getOrDefault(data, List.of()),
                                        registroPontoServico.calcularHorasDia(
                                                porDia.getOrDefault(data, List.of())),
                                        esperadoNoDia(periodo, data),
                                        avisos.getOrDefault(data, List.of()))));
        return dias;
    }

    private static double esperadoNoDia(Periodo periodo, LocalDate data) {
        if (!periodo.esperaTrabalhoEm(data)) {
            return 0;
        }
        double horas = CalculoDaJornada.horasNoDia(periodo.vigencias(), data, periodo.dias());
        return Math.round(horas * 100.0) / 100.0;
    }

    /** Originais, incluídas e desconsideradas de cada dia, em ordem de hora. */
    private Map<LocalDate, List<EspelhoMensal.Marca>> marcasDe(
            Funcionario f, List<Marcacao> efetivas, LocalDateTime inicio, LocalDateTime fim) {
        List<EspelhoMensal.Marca> todas = new ArrayList<>();
        efetivas.forEach(m -> todas.add(marca(m, false, null)));
        marcacoesEfetivas
                .desconsideradasDoFuncionario(f.getId(), inicio, fim)
                .forEach(d -> todas.add(marca(d.marcacao(), true, d.motivo())));
        todas.sort(Comparator.comparing(EspelhoMensal.Marca::hora));
        return todas.stream().collect(Collectors.groupingBy(m -> m.hora().toLocalDate()));
    }

    private static EspelhoMensal.Marca marca(Marcacao m, boolean desconsiderada, String motivo) {
        return new EspelhoMensal.Marca(
                m.getHoraMarcacao(), m.getTipoMarcacao(), m.incluida(), desconsiderada, motivo);
    }

    private Map<LocalDate, List<String>> avisosDe(
            Funcionario f, List<Marcacao> efetivas, Periodo periodo, LocalDate hoje) {
        Map<LocalDate, List<String>> avisos = new HashMap<>();
        var diasComMarcacao =
                efetivas.stream()
                        .map(m -> m.getHoraMarcacao().toLocalDate())
                        .collect(java.util.stream.Collectors.toSet());
        periodo.inicio()
                .datesUntil(periodo.fim().toLocalDate().plusDays(1))
                .filter(periodo.dias().emFerias())
                .forEach(dia -> {
                    var avisosDoDia = avisos.computeIfAbsent(dia, d -> new ArrayList<>());
                    avisosDoDia.add("Férias");
                    if (diasComMarcacao.contains(dia)) avisosDoDia.add("Trabalho durante férias");
                });
        jornadaServico
                .feriadosDoPeriodo(f, periodo.inicio(), periodo.fim().toLocalDate())
                .forEach(d ->
                        avisos.computeIfAbsent(d.data(), data -> new ArrayList<>())
                                .add(
                                        (d.tipo() == CalendarioNacional.Tipo.FACULTATIVO
                                                        ? "Ponto facultativo: "
                                                        : "Feriado: ")
                                                + d.nome()));
        registroPontoServico
                .pendenciasDe(efetivas, hoje)
                .forEach(p ->
                        avisos.computeIfAbsent(LocalDate.parse(p.dia()), data -> new ArrayList<>())
                                .add(p.mensagem()));
        return avisos;
    }

    private EspelhoMensal.Totais totaisDe(Funcionario f, Periodo periodo, boolean parcial) {
        // Sem nenhum ponto o banco de horas é todo zero, mesmo que haja compensação lançada.
        if (periodo.primeiroPonto().isEmpty()) {
            return new EspelhoMensal.Totais(0, 0, 0, 0, 0);
        }
        LocalDate primeiroPonto = periodo.primeiroPonto().get();
        LocalDate ultimoDia = periodo.fim().toLocalDate();
        List<Marcacao> desdeOInicio =
                marcacoesEfetivas.doFuncionario(f.getId(), DESDE_O_INICIO, periodo.fim());
        List<Marcacao> doMes =
                desdeOInicio.stream()
                        .filter(m -> !m.getHoraMarcacao().toLocalDate().isBefore(periodo.inicio()))
                        .toList();
        List<Compensacao> todas =
                compensacoes.findByFuncionarioIdOrderByDataCompensacaoDesc(f.getId());

        double trabalhado = registroPontoServico.calcularTotalHoras(doMes);
        double esperado =
                jornadaServico.horasEsperadas(
                        periodo.vigencias(),
                        maisTarde(periodo.inicio(), primeiroPonto),
                        ultimoDia,
                        periodo.dias());
        double compensadoNoMes =
                somar(
                        todas.stream()
                                .filter(c ->
                                        YearMonth.from(c.getDataCompensacao())
                                                .equals(YearMonth.from(periodo.inicio()))));
        // No mês corrente entram todas, inclusive as de data futura, como no banco de horas.
        double compensadoAteAqui =
                somar(
                        todas.stream()
                                .filter(c ->
                                        parcial || !c.getDataCompensacao().isAfter(ultimoDia)));
        return new EspelhoMensal.Totais(
                trabalhado,
                esperado,
                BancoHorasServico.saldoDe(trabalhado, esperado, 0),
                compensadoNoMes,
                BancoHorasServico.saldoDe(
                        registroPontoServico.calcularTotalHoras(desdeOInicio),
                        jornadaServico.horasEsperadas(
                                periodo.vigencias(), primeiroPonto, ultimoDia, periodo.dias()),
                        compensadoAteAqui));
    }

    private static LocalDate maisTarde(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static double somar(Stream<Compensacao> itens) {
        return itens.mapToDouble(Compensacao::getHorasCompensadas).sum();
    }
}
