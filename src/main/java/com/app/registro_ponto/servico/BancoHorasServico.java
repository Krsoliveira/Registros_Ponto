package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dto.BancoHorasDTO;
import com.app.registro_ponto.modelo.Compensacao;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.repositorio.CompensacaoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BancoHorasServico {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** O saldo aparece igual em qualquer servidor, com vírgula decimal. */
    private static final Locale PT_BR = Locale.of("pt", "BR");

    private final FuncionarioRepositorio funcionarioRepositorio;
    private final MarcacoesEfetivas marcacoesEfetivas;
    private final CompensacaoRepositorio compensacaoRepositorio;
    private final RegistroPontoServico registroPontoServico;
    private final JornadaServico jornadaServico;
    private final Clock relogio;

    public BancoHorasServico(
            FuncionarioRepositorio funcionarioRepositorio,
            MarcacoesEfetivas marcacoesEfetivas,
            CompensacaoRepositorio compensacaoRepositorio,
            RegistroPontoServico registroPontoServico,
            JornadaServico jornadaServico,
            Clock relogio) {
        this.funcionarioRepositorio = funcionarioRepositorio;
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.compensacaoRepositorio = compensacaoRepositorio;
        this.registroPontoServico = registroPontoServico;
        this.jornadaServico = jornadaServico;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public BancoHorasDTO getBancoHoras(String matricula) {
        Funcionario f =
                funcionarioRepositorio
                        .findByMatricula(matricula)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));

        LocalDateTime fim = LocalDateTime.now(relogio);

        // O primeiro ponto registrado define desde quando se espera trabalho.
        Optional<LocalDate> primeiroPonto = marcacoesEfetivas.primeiroDiaRegistrado(f.getId());

        // Sem nenhum registro: banco de horas zerado
        if (primeiroPonto.isEmpty()) {
            BancoHorasDTO dto = new BancoHorasDTO();
            dto.setSaldo(0.0);
            dto.setSaldoFormatado("0h");
            dto.setTotalTrabalhado(0.0);
            dto.setTotalEsperado(0.0);
            dto.setTotalCompensado(0.0);
            dto.setCompensacoes(List.of());
            return dto;
        }

        // Cálculo cumulativo desde o primeiro ponto batido — sem restrição de mês. Só contam as
        // marcações efetivas, originais e incluídas.
        List<Marcacao> todosRegistros =
                marcacoesEfetivas.doFuncionario(f.getId(), LocalDateTime.of(2000, 1, 1, 0, 0), fim);

        double totalTrabalhado = registroPontoServico.calcularTotalHoras(todosRegistros);

        // Cada dia com a carga vigente naquele dia (#147): trocar a carga não recalcula o passado.
        double totalEsperado =
                jornadaServico.horasEsperadas(f, primeiroPonto.get(), fim.toLocalDate());

        double totalCompensado =
                compensacaoRepositorio.sumHorasCompensadasByFuncionarioId(f.getId());

        double saldo = saldoDe(totalTrabalhado, totalEsperado, totalCompensado);

        List<Compensacao> compensacoes =
                compensacaoRepositorio.findByFuncionarioIdOrderByDataCompensacaoDesc(f.getId());

        List<BancoHorasDTO.CompensacaoResponseDTO> compDTOs =
                compensacoes.stream()
                        .map(c -> {
                            BancoHorasDTO.CompensacaoResponseDTO dto =
                                    new BancoHorasDTO.CompensacaoResponseDTO();
                            dto.setId(c.getId());
                            dto.setMotivo(c.getMotivo());
                            dto.setHorasCompensadas(c.getHorasCompensadas());
                            dto.setTipo(c.getTipo().name());
                            dto.setTipoLabel(c.getTipo().getLabel());
                            dto.setDataCompensacao(c.getDataCompensacao().format(FMT));
                            dto.setCriadoEm(
                                    c.getCriadoEm()
                                            .format(
                                                    DateTimeFormatter.ofPattern(
                                                            "dd/MM/yyyy HH:mm")));
                            return dto;
                        })
                        .collect(Collectors.toList());

        BancoHorasDTO dto = new BancoHorasDTO();
        dto.setSaldo(saldo);
        dto.setSaldoFormatado(formatarSaldo(saldo));
        dto.setTotalTrabalhado(totalTrabalhado);
        dto.setTotalEsperado(totalEsperado);
        dto.setTotalCompensado(totalCompensado);
        dto.setCompensacoes(compDTOs);
        return dto;
    }

    /** A conta do saldo, a mesma no banco de horas e no espelho do mês. */
    static double saldoDe(double trabalhado, double esperado, double compensado) {
        return Math.round((trabalhado - esperado - compensado) * 100.0) / 100.0;
    }

    public double getSaldoAtual(String matricula) {
        return getBancoHoras(matricula).getSaldo();
    }

    private String formatarSaldo(double saldo) {
        if (saldo > 0) return String.format(PT_BR, "+%.1fh", saldo);
        if (saldo < 0) return String.format(PT_BR, "%.1fh", saldo);
        return "0h";
    }
}
