package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dto.DashboardAdminDTO;
import com.app.registro_ponto.dto.DashboardFuncionarioDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardServico {

    private static final int TAMANHO_DO_HISTORICO_RECENTE = 10;

    private final FuncionarioRepositorio funcionarioRepositorio;
    private final RegistroPontoRepositorio registroPontoRepositorio;
    private final MarcacoesEfetivas marcacoesEfetivas;
    private final RegistroPontoServico registroPontoServico;
    private final BancoHorasServico bancoHorasServico;
    private final JornadaServico jornadaServico;
    private final Clock relogio;

    public DashboardServico(
            FuncionarioRepositorio funcionarioRepositorio,
            RegistroPontoRepositorio registroPontoRepositorio,
            MarcacoesEfetivas marcacoesEfetivas,
            RegistroPontoServico registroPontoServico,
            BancoHorasServico bancoHorasServico,
            JornadaServico jornadaServico,
            Clock relogio) {
        this.funcionarioRepositorio = funcionarioRepositorio;
        this.registroPontoRepositorio = registroPontoRepositorio;
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.registroPontoServico = registroPontoServico;
        this.bancoHorasServico = bancoHorasServico;
        this.jornadaServico = jornadaServico;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public DashboardAdminDTO getDashboardAdmin() {
        LocalDateTime agora = LocalDateTime.now(relogio);
        LocalDateTime inicioSemana = agora.with(DayOfWeek.MONDAY).with(LocalTime.MIN);
        LocalDateTime inicioMes =
                agora.with(TemporalAdjusters.firstDayOfMonth()).with(LocalTime.MIN);
        LocalDateTime inicio7Dias = agora.minusDays(6).with(LocalTime.MIN);
        LocalDateTime inicioDia = LocalDate.now(relogio).atStartOfDay();

        List<Funcionario> funcionarios = funcionarioRepositorio.findAll();
        // Semana, mês e 7 dias se sobrepõem: uma consulta só, desde o mais antigo dos três inícios.
        LocalDateTime desde = menor(inicioSemana, inicioMes, inicio7Dias);
        // As horas contam as marcações originais e as incluídas; os "últimos registros" são só as
        // do REP (as incluídas aparecem identificadas no relatório e na auditoria).
        List<Marcacao> doPeriodo = marcacoesEfetivas.detodos(desde, agora);
        List<Marcacao> registrosSemana = aPartirDe(doPeriodo, inicioSemana);
        List<Marcacao> registrosMes = aPartirDe(doPeriodo, inicioMes);
        List<Marcacao> registros7Dias = aPartirDe(doPeriodo, inicio7Dias);
        long pontoAberto = contarPontosAbertos(aPartirDe(doPeriodo, inicioDia));

        DashboardAdminDTO dto = new DashboardAdminDTO();
        dto.setTotalFuncionarios(funcionarios.size());
        dto.setFuncionariosComPontoAberto(pontoAberto);
        dto.setTotalHorasSemana(registroPontoServico.calcularTotalHoras(registrosSemana));
        dto.setTotalHorasMes(registroPontoServico.calcularTotalHoras(registrosMes));
        dto.setHorasPorDia(calcularHorasPorDia(registros7Dias));
        dto.setTopHorasExtras(
                calcularTopHorasExtras(funcionarios, registrosSemana, inicioSemana.toLocalDate()));
        dto.setUltimosRegistros(montarUltimosRegistros(somenteOriginais(registros7Dias)));
        return dto;
    }

    /** Quem tem entrada hoje e ainda não tem saída final, pelas marcações que contam. */
    private static long contarPontosAbertos(List<Marcacao> deHoje) {
        Set<Long> comSaidaFinal =
                deHoje.stream()
                        .filter(m -> m.getTipoMarcacao() == TipoMarcacao.SAIDA_FINAL)
                        .map(Marcacao::idDoFuncionario)
                        .collect(Collectors.toSet());
        return deHoje.stream()
                .filter(m -> m.getTipoMarcacao().isEntrada())
                .map(Marcacao::idDoFuncionario)
                .distinct()
                .filter(id -> !comSaidaFinal.contains(id))
                .count();
    }

    @Transactional(readOnly = true)
    public DashboardFuncionarioDTO getDashboardFuncionario(String matricula) {
        Funcionario f =
                funcionarioRepositorio
                        .findByMatricula(matricula)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));

        LocalDateTime agora = LocalDateTime.now(relogio);
        LocalDateTime inicioSemana = agora.with(DayOfWeek.MONDAY).with(LocalTime.MIN);
        LocalDateTime inicioMes =
                agora.with(TemporalAdjusters.firstDayOfMonth()).with(LocalTime.MIN);
        LocalDateTime inicio7Dias = agora.minusDays(6).with(LocalTime.MIN);
        LocalDateTime inicioDia = LocalDate.now(relogio).atStartOfDay();

        // Semana, mês e 7 dias se sobrepõem: uma consulta só (originais e incluídas), a partir do
        // mais antigo dos três inícios.
        List<Marcacao> doPeriodo =
                marcacoesEfetivas.doFuncionario(
                        f.getId(), menor(inicioSemana, inicioMes, inicio7Dias), agora);
        List<Marcacao> semana = aPartirDe(doPeriodo, inicioSemana);
        List<Marcacao> mes = aPartirDe(doPeriodo, inicioMes);
        List<Marcacao> dias7 = aPartirDe(doPeriodo, inicio7Dias);
        List<Marcacao> hoje = aPartirDe(doPeriodo, inicioDia);

        boolean dentroDoTrabalho =
                !hoje.isEmpty() && hoje.get(hoje.size() - 1).getTipoMarcacao().isEntrada();

        double horasSemana = registroPontoServico.calcularTotalHoras(semana);
        double horasMes = registroPontoServico.calcularTotalHoras(mes);
        LocalDate segunda = inicioSemana.toLocalDate();
        double horasExtras =
                horasAlemDaSemana(
                        horasSemana,
                        jornadaServico.vigenciasDe(f),
                        segunda,
                        jornadaServico.diasDeTrabalho(f, segunda, segunda.plusDays(6)));

        double saldo = bancoHorasServico.getSaldoAtual(matricula);

        List<RegistroPontoDTO> historico =
                registroPontoServico.recentesParaExibir(
                        dias7,
                        marcacoesEfetivas.desconsideradasDoFuncionario(
                                f.getId(), inicio7Dias, agora),
                        TAMANHO_DO_HISTORICO_RECENTE);

        DashboardFuncionarioDTO dto = new DashboardFuncionarioDTO();
        dto.setNomeFuncionario(f.getNome());
        dto.setTurno(f.getTurno());
        dto.setDentroDoTrabalho(dentroDoTrabalho);
        dto.setHorasSemana(horasSemana);
        dto.setHorasMes(horasMes);
        dto.setHorasExtras(horasExtras);
        dto.setSaldoBancoHoras(saldo);
        dto.setSaldoFormatado(
                saldo > 0
                        ? String.format("+%.1fh", saldo)
                        : saldo < 0 ? String.format("%.1fh", saldo) : "0h");
        dto.setHorasPorDia(calcularHorasPorDia(dias7));
        dto.setHistoricoRecente(historico);
        return dto;
    }

    // ── HELPERS ────────────────────────────────────────────────

    /**
     * Horas além do esperado da semana inteira (segunda a domingo), com a carga vigente em cada dia
     * (#147). Sem troca de carga na semana, o esperado é a própria carga semanal.
     */
    private double horasAlemDaSemana(
            double trabalhadas,
            List<Vigencia> vigencias,
            LocalDate segunda,
            Predicate<LocalDate> diasDeTrabalho) {
        double esperado =
                jornadaServico.horasEsperadas(
                        vigencias, segunda, segunda.plusDays(6), diasDeTrabalho);
        return Math.max(0, Math.round((trabalhadas - esperado) * 100.0) / 100.0);
    }

    private static LocalDateTime menor(LocalDateTime a, LocalDateTime b, LocalDateTime c) {
        return a.isBefore(b) ? (a.isBefore(c) ? a : c) : (b.isBefore(c) ? b : c);
    }

    /**
     * Marcações com hora a partir do início (a lista já está limitada ao "agora" pela consulta).
     */
    private static List<Marcacao> aPartirDe(List<Marcacao> lista, LocalDateTime inicio) {
        return lista.stream().filter(r -> !r.getHoraMarcacao().isBefore(inicio)).toList();
    }

    private static List<RegistroPonto> somenteOriginais(List<Marcacao> lista) {
        return lista.stream().filter(m -> !m.incluida()).map(m -> (RegistroPonto) m).toList();
    }

    private List<DashboardAdminDTO.HorasPorDiaDTO> calcularHorasPorDia(List<Marcacao> marcacoes) {
        Map<LocalDate, Double> mapa = new LinkedHashMap<>();
        LocalDate hoje = LocalDate.now(relogio);
        for (int i = 6; i >= 0; i--) mapa.put(hoje.minusDays(i), 0.0);

        Map<LocalDate, List<Marcacao>> porDia =
                marcacoes.stream()
                        .collect(Collectors.groupingBy(p -> p.getHoraMarcacao().toLocalDate()));

        porDia.forEach((dia, lista) -> {
            if (mapa.containsKey(dia)) mapa.put(dia, registroPontoServico.calcularHorasDia(lista));
        });

        return mapa.entrySet().stream()
                .map(e ->
                        new DashboardAdminDTO.HorasPorDiaDTO(
                                e.getKey()
                                        .getDayOfWeek()
                                        .getDisplayName(TextStyle.SHORT, new Locale("pt", "BR")),
                                Math.round(e.getValue() * 100.0) / 100.0))
                .collect(Collectors.toList());
    }

    private List<DashboardAdminDTO.FuncionarioResumoDTO> calcularTopHorasExtras(
            List<Funcionario> funcionarios, List<Marcacao> semana, LocalDate segunda) {
        Map<Long, List<Marcacao>> porFunc =
                semana.stream().collect(Collectors.groupingBy(Marcacao::idDoFuncionario));
        // Uma consulta para as vigências e uma para os feriados de todos (sem N+1).
        Map<Long, List<Vigencia>> vigencias = jornadaServico.vigenciasDe(funcionarios);
        Map<Long, Predicate<LocalDate>> diasDeTrabalho =
                jornadaServico.diasDeTrabalho(funcionarios, segunda, segunda.plusDays(6));

        return funcionarios.stream()
                .map(f -> {
                    double total =
                            registroPontoServico.calcularTotalHoras(
                                    porFunc.getOrDefault(f.getId(), Collections.emptyList()));
                    double extras =
                            horasAlemDaSemana(
                                    total,
                                    vigencias.get(f.getId()),
                                    segunda,
                                    diasDeTrabalho.get(f.getId()));
                    DashboardAdminDTO.FuncionarioResumoDTO r =
                            new DashboardAdminDTO.FuncionarioResumoDTO();
                    r.setNome(f.getNome());
                    r.setMatricula(f.getMatricula());
                    r.setTotalHoras(total);
                    r.setHorasExtras(extras);
                    return r;
                })
                .filter(r -> r.getHorasExtras() > 0)
                .sorted(
                        Comparator.comparingDouble(
                                        DashboardAdminDTO.FuncionarioResumoDTO::getHorasExtras)
                                .reversed())
                .limit(5)
                .collect(Collectors.toList());
    }

    private List<DashboardAdminDTO.RegistroRecenteDTO> montarUltimosRegistros(
            List<RegistroPonto> marcacoes) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd/MM HH:mm");
        return marcacoes.stream()
                .sorted(Comparator.comparing(RegistroPonto::getHoraMarcacao).reversed())
                .limit(10)
                .map(r -> {
                    DashboardAdminDTO.RegistroRecenteDTO d =
                            new DashboardAdminDTO.RegistroRecenteDTO();
                    d.setNomeFuncionario(r.getFuncionario().getNome());
                    d.setMatricula(r.getFuncionario().getMatricula());
                    d.setTipo(r.getTipoMarcacao().name());
                    d.setTipoLabel(r.getTipoMarcacao().getLabel());
                    d.setHorario(r.getHoraMarcacao().format(fmt));
                    d.setNomeLocal(r.getNomeLocal());
                    // A coordenada de outros funcionários é do auditor, não do administrador.
                    d.setLocalizacaoRestrita(true);
                    return d;
                })
                .collect(Collectors.toList());
    }
}
