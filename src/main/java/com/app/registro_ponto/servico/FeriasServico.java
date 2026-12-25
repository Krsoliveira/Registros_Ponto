package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.FeriasDTO;
import com.app.registro_ponto.modelo.FeriasCancelamento;
import com.app.registro_ponto.modelo.FeriasPeriodo;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.*;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cadastro de férias. O mesmo bloqueio usado para marcar ponto serializa o cadastro. */
@Service
public class FeriasServico {
    private final FeriasPeriodoRepositorio periodos;
    private final FeriasCancelamentoRepositorio cancelamentos;
    private final FuncionarioRepositorio funcionarios;
    private final RegistroPontoRepositorio registros;
    private final TratamentoMarcacaoRepositorio tratamentos;
    private final TrilhaServico trilha;
    private final MarcacoesEfetivas marcacoesEfetivas;
    private final Clock relogio;

    public FeriasServico(
            FeriasPeriodoRepositorio periodos,
            FeriasCancelamentoRepositorio cancelamentos,
            FuncionarioRepositorio funcionarios,
            RegistroPontoRepositorio registros,
            TratamentoMarcacaoRepositorio tratamentos,
            TrilhaServico trilha,
            MarcacoesEfetivas marcacoesEfetivas,
            Clock relogio) {
        this.periodos = periodos;
        this.cancelamentos = cancelamentos;
        this.funcionarios = funcionarios;
        this.registros = registros;
        this.tratamentos = tratamentos;
        this.trilha = trilha;
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public List<FeriasDTO> historico(Long funcionarioId) {
        if (funcionarioId == null || !funcionarios.existsById(funcionarioId)) {
            throw new IllegalArgumentException("Funcionário não encontrado.");
        }
        return periodos.historico(funcionarioId).stream().map(FeriasDTO::de).toList();
    }

    /** Dias de trabalho com marcações efetivas dentro dos períodos de férias. */
    @Transactional(readOnly = true)
    public List<FeriasDTO.Ocorrencia> ocorrencias(Long funcionarioId) {
        if (funcionarioId == null || !funcionarios.existsById(funcionarioId)) {
            throw new IllegalArgumentException("Funcionário não encontrado.");
        }
        LocalDate hoje = LocalDate.now(relogio);
        Map<LocalDate, Long> porDia = new TreeMap<>(Comparator.reverseOrder());
        for (FeriasPeriodo periodo : periodos.historico(funcionarioId)) {
            LocalDate fim = periodo.fimEfetivo().isAfter(hoje) ? hoje : periodo.fimEfetivo();
            if (fim.isBefore(periodo.getInicio())) continue;
            marcacoesEfetivas
                    .doFuncionario(
                            funcionarioId,
                            periodo.getInicio().atStartOfDay(),
                            fim.atTime(LocalTime.MAX))
                    .forEach(m -> porDia.merge(m.getHoraMarcacao().toLocalDate(), 1L, Long::sum));
        }
        return porDia.entrySet().stream()
                .map(e -> new FeriasDTO.Ocorrencia(e.getKey(), e.getValue()))
                .toList();
    }

    @Transactional
    public FeriasDTO criar(Usuario ator, FeriasDTO.Criar pedido) {
        LocalDate hoje = LocalDate.now(relogio);
        if (pedido == null
                || pedido.funcionarioId() == null
                || pedido.inicio() == null
                || pedido.fim() == null) {
            throw new IllegalArgumentException("Informe o funcionário, o início e o fim.");
        }
        if (pedido.inicio().isBefore(hoje)
                || pedido.fim().isBefore(pedido.inicio())
                || pedido.fim().equals(LocalDate.MAX)) {
            throw new IllegalArgumentException("Informe um período válido a partir de hoje.");
        }
        funcionarios
                .findByIdParaMarcar(pedido.funcionarioId())
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        if (periodos
                .noPeriodo(List.of(pedido.funcionarioId()), pedido.inicio(), pedido.fim())
                .stream()
                .anyMatch(p -> p.sobrepoe(pedido.inicio(), pedido.fim()))) {
            throw new IllegalArgumentException("Já existem férias neste período.");
        }
        var inicio = pedido.inicio().atStartOfDay();
        var fimExclusivo = pedido.fim().plusDays(1).atStartOfDay();
        if (registros.existsByFuncionarioIdAndHoraMarcacaoGreaterThanEqualAndHoraMarcacaoLessThan(
                        pedido.funcionarioId(), inicio, fimExclusivo)
                || tratamentos
                        .existsByFuncionarioIdAndHoraDeclaradaGreaterThanEqualAndHoraDeclaradaLessThan(
                                pedido.funcionarioId(), inicio, fimExclusivo)) {
            throw new IllegalArgumentException(
                    "O período contém marcações. Confira os registros antes de cadastrar.");
        }
        FeriasPeriodo f =
                periodos.save(
                        new FeriasPeriodo(
                                pedido.funcionarioId(),
                                pedido.inicio(),
                                pedido.fim(),
                                relogio.instant(),
                                ator.getId()));
        trilha.registrar(
                TipoEvento.FERIAS_CADASTRADAS,
                ator,
                null,
                "ferias=%d;funcionario=%d;inicio=%s;fim=%s"
                        .formatted(
                                f.getId(), pedido.funcionarioId(), pedido.inicio(), pedido.fim()));
        return FeriasDTO.de(f);
    }

    @Transactional
    public FeriasDTO cancelar(Usuario ator, Long id, FeriasDTO.Cancelar pedido) {
        Long funcionarioId =
                periodos.funcionarioId(id)
                        .orElseThrow(() -> new IllegalArgumentException("Férias não encontradas."));
        funcionarios
                .findByIdParaMarcar(funcionarioId)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        // A leitura do período acontece depois do bloqueio.
        FeriasPeriodo f =
                periodos.buscar(id)
                        .orElseThrow(() -> new IllegalArgumentException("Férias não encontradas."));
        if (f.getCancelamento() != null) {
            throw new IllegalArgumentException("Este período já foi cancelado.");
        }
        LocalDate hoje = LocalDate.now(relogio);
        if (pedido == null
                || pedido.efetivoDesde() == null
                || pedido.motivo() == null
                || pedido.efetivoDesde().isBefore(hoje)
                || pedido.efetivoDesde().isBefore(f.getInicio())
                || pedido.efetivoDesde().isAfter(f.getFim())) {
            throw new IllegalArgumentException(
                    "Informe a data efetiva entre hoje e o fim das férias e o motivo.");
        }
        FeriasCancelamento c =
                new FeriasCancelamento(
                        f, pedido.efetivoDesde(), pedido.motivo(), relogio.instant(), ator.getId());
        cancelamentos.save(c);
        trilha.registrar(
                TipoEvento.FERIAS_CANCELADAS,
                ator,
                null,
                "ferias=%d;efetivoDesde=%s;motivo=%s"
                        .formatted(id, pedido.efetivoDesde(), pedido.motivo()));
        return new FeriasDTO(
                f.getId(),
                f.getFuncionarioId(),
                f.getInicio(),
                f.getFim(),
                pedido.efetivoDesde(),
                pedido.motivo());
    }

    @Transactional(readOnly = true)
    public Optional<LocalDate> ateQuando(Long id, LocalDate dia) {
        return periodos.noPeriodo(List.of(id), dia, dia).stream()
                .filter(p -> p.contem(dia))
                .map(FeriasPeriodo::fimEfetivo)
                .findFirst();
    }

    /** Uma consulta para todos os funcionários da tela. */
    @Transactional(readOnly = true)
    public Map<Long, List<FeriasPeriodo>> noPeriodo(
            Collection<Long> ids, LocalDate inicio, LocalDate fim) {
        if (ids.isEmpty()) return Map.of();
        return periodos.noPeriodo(ids, inicio, fim).stream()
                .filter(p -> p.sobrepoe(inicio, fim))
                .collect(Collectors.groupingBy(FeriasPeriodo::getFuncionarioId));
    }
}
