package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dto.BancoHorasDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.repositorio.CompensacaoRepositorio;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BancoHorasServicoTest {

    private static final long ID = 1L;
    private static final String MATRICULA = "M001";
    private static final double HORAS_DO_DIA_TRABALHADO = 8.0;

    private FuncionarioRepositorio funcionarios;
    private RegistroPontoRepositorio registros;
    private CompensacaoRepositorio compensacoes;
    private BancoHorasServico servico;

    @BeforeEach
    void preparar() {
        funcionarios = mock(FuncionarioRepositorio.class);
        registros = mock(RegistroPontoRepositorio.class);
        compensacoes = mock(CompensacaoRepositorio.class);
        // Mesmo relógio do código de teste, que calcula "hoje" com LocalDate.now()
        Clock relogio = Clock.systemDefaultZone();
        // Sem vigência gravada: vale a carga do cadastro desde sempre.
        JornadaServico jornada =
                new JornadaServico(
                        mock(JornadaFuncionarioRepositorio.class),
                        new CalendarioServico(mock(FeriadoRepositorio.class)),
                        relogio,
                        org.mockito.Mockito.mock(FeriasServico.class));
        MarcacoesEfetivas efetivas =
                new MarcacoesEfetivas(
                        registros,
                        mock(TratamentoMarcacaoRepositorio.class),
                        mock(
                                com.app.registro_ponto.repositorio
                                        .DesconsideracaoMarcacaoRepositorio.class));
        RegistroPontoServico registroPontoServico =
                new RegistroPontoServico(
                        funcionarios,
                        registros,
                        mock(EstabelecimentoRepositorio.class),
                        relogio,
                        mock(EntityManager.class),
                        efetivas,
                        jornada);
        servico =
                new BancoHorasServico(
                        funcionarios,
                        efetivas,
                        compensacoes,
                        registroPontoServico,
                        jornada,
                        relogio);
    }

    private void funcionarioComCarga(int cargaSemanal) {
        Funcionario f = new Funcionario(MATRICULA, "Maria Teste", "Comercial", cargaSemanal);
        f.setId(ID);
        when(funcionarios.findByMatricula(MATRICULA)).thenReturn(Optional.of(f));
    }

    /** Um dia de 8 horas de trabalho no dia informado, sem nenhum outro registro. */
    private void umDiaTrabalhadoEm(LocalDate dia) {
        RegistroPonto entrada = new RegistroPonto();
        entrada.setTipoMarcacao(TipoMarcacao.ENTRADA);
        entrada.setHoraMarcacao(LocalDateTime.of(dia, LocalTime.of(8, 0)));
        RegistroPonto saida = new RegistroPonto();
        saida.setTipoMarcacao(TipoMarcacao.SAIDA_FINAL);
        saida.setHoraMarcacao(LocalDateTime.of(dia, LocalTime.of(8, 0).plusHours(8)));
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any()))
                .thenReturn(List.of(entrada, saida));
        when(registros.findFirstByFuncionarioIdOrderByHoraMarcacaoAsc(ID))
                .thenReturn(Optional.of(entrada));
    }

    /** Só a entrada, sem saída: nenhuma hora trabalhada. */
    private void apenasEntradaEm(LocalDate dia) {
        RegistroPonto entrada = new RegistroPonto();
        entrada.setTipoMarcacao(TipoMarcacao.ENTRADA);
        entrada.setHoraMarcacao(LocalDateTime.of(dia, LocalTime.of(8, 0)));
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any()))
                .thenReturn(List.of(entrada));
        when(registros.findFirstByFuncionarioIdOrderByHoraMarcacaoAsc(ID))
                .thenReturn(Optional.of(entrada));
    }

    /**
     * Dias de segunda a sexta, inclusive, menos os feriados nacionais (as datas do calendário são
     * conferidas à parte em {@code CalendarioNacionalTest}; o teste usa o relógio real).
     */
    private static long diasUteis(LocalDate inicio, LocalDate fim) {
        Set<LocalDate> feriados =
                inicio.datesUntil(fim.plusDays(1))
                        .map(LocalDate::getYear)
                        .distinct()
                        .flatMap(ano -> CalendarioNacional.doAno(ano).stream())
                        .filter(d -> d.tipo() == CalendarioNacional.Tipo.FERIADO)
                        .map(CalendarioNacional.Data::data)
                        .collect(Collectors.toSet());
        return inicio.datesUntil(fim.plusDays(1))
                .filter(d ->
                        d.getDayOfWeek() != DayOfWeek.SATURDAY
                                && d.getDayOfWeek() != DayOfWeek.SUNDAY
                                && !feriados.contains(d))
                .count();
    }

    private static double duasCasas(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }

    @Test
    @DisplayName("sem nenhum registro o banco de horas fica zerado")
    void semRegistros() {
        funcionarioComCarga(40);
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any())).thenReturn(List.of());

        BancoHorasDTO dto = servico.getBancoHoras(MATRICULA);

        assertThat(dto.getSaldo()).isZero();
        assertThat(dto.getSaldoFormatado()).isEqualTo("0h");
        assertThat(dto.getTotalEsperado()).isZero();
        assertThat(dto.getCompensacoes()).isEmpty();
    }

    @Test
    @DisplayName("matrícula inexistente é recusada")
    void funcionarioInexistente() {
        when(funcionarios.findByMatricula("X")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servico.getBancoHoras("X"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
    }

    @Test
    @DisplayName("saldo é o trabalhado menos o esperado desde o primeiro ponto")
    void saldoDesdeOPrimeiroPonto() {
        funcionarioComCarga(40);
        LocalDate primeiro = LocalDate.now().minusDays(14);
        umDiaTrabalhadoEm(primeiro);

        BancoHorasDTO dto = servico.getBancoHoras(MATRICULA);

        double esperado = duasCasas(diasUteis(primeiro, LocalDate.now()) * 40 / 5.0);
        assertThat(dto.getTotalTrabalhado()).isEqualTo(HORAS_DO_DIA_TRABALHADO);
        assertThat(dto.getTotalEsperado()).isEqualTo(esperado);
        assertThat(dto.getSaldo()).isEqualTo(duasCasas(HORAS_DO_DIA_TRABALHADO - esperado));
    }

    @Test
    @DisplayName("cada hora compensada reduz o saldo na mesma medida")
    void compensacaoReduzOSaldo() {
        funcionarioComCarga(40);
        umDiaTrabalhadoEm(LocalDate.now().minusDays(14));
        when(compensacoes.sumHorasCompensadasByFuncionarioId(ID)).thenReturn(0.0);
        double semCompensacao = servico.getBancoHoras(MATRICULA).getSaldo();

        when(compensacoes.sumHorasCompensadasByFuncionarioId(ID)).thenReturn(2.5);
        BancoHorasDTO comCompensacao = servico.getBancoHoras(MATRICULA);

        assertThat(comCompensacao.getTotalCompensado()).isEqualTo(2.5);
        assertThat(duasCasas(semCompensacao - comCompensacao.getSaldo())).isEqualTo(2.5);
    }

    @Test
    @DisplayName("sábado e domingo não geram horas esperadas")
    void fimDeSemanaNaoConta() {
        funcionarioComCarga(40);
        LocalDate sabado = LocalDate.now().minusDays(8);
        while (sabado.getDayOfWeek() != DayOfWeek.SATURDAY) {
            sabado = sabado.minusDays(1);
        }
        LocalDate segundaSeguinte = sabado.plusDays(2);

        umDiaTrabalhadoEm(sabado);
        double esperadoComecandoNoSabado = servico.getBancoHoras(MATRICULA).getTotalEsperado();
        umDiaTrabalhadoEm(segundaSeguinte);
        double esperadoComecandoNaSegunda = servico.getBancoHoras(MATRICULA).getTotalEsperado();

        assertThat(esperadoComecandoNoSabado).isEqualTo(esperadoComecandoNaSegunda);
    }

    @Test
    @DisplayName("carga semanal menor gera proporcionalmente menos horas esperadas")
    void cargaProporcional() {
        LocalDate primeiro = LocalDate.now().minusDays(14);
        funcionarioComCarga(40);
        umDiaTrabalhadoEm(primeiro);
        double esperado40 = servico.getBancoHoras(MATRICULA).getTotalEsperado();

        funcionarioComCarga(20);
        double esperado20 = servico.getBancoHoras(MATRICULA).getTotalEsperado();

        assertThat(esperado20).isEqualTo(duasCasas(esperado40 / 2));
    }

    @Test
    @DisplayName("quem trabalhou menos que o esperado fica com saldo negativo")
    void saldoNegativo() {
        funcionarioComCarga(40);
        apenasEntradaEm(LocalDate.now().minusDays(14));

        BancoHorasDTO dto = servico.getBancoHoras(MATRICULA);

        assertThat(dto.getTotalTrabalhado()).isZero();
        assertThat(dto.getSaldo()).isNegative();
        assertThat(dto.getSaldoFormatado()).startsWith("-");
    }

    @Test
    @DisplayName("quem trabalhou mais que o esperado fica com saldo positivo")
    void saldoPositivo() {
        funcionarioComCarga(1);
        umDiaTrabalhadoEm(LocalDate.now().minusDays(14));

        BancoHorasDTO dto = servico.getBancoHoras(MATRICULA);

        assertThat(dto.getSaldo()).isPositive();
        assertThat(dto.getSaldoFormatado()).startsWith("+");
    }

    @Test
    @DisplayName("o saldo formatado usa vírgula decimal, seja qual for o idioma do servidor")
    void saldoFormatadoNaoDependeDoIdiomaDoServidor() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            funcionarioComCarga(1);
            umDiaTrabalhadoEm(LocalDate.now().minusDays(14));

            String formatado = servico.getBancoHoras(MATRICULA).getSaldoFormatado();

            assertThat(formatado).matches("\\+\\d+,\\dh");
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    @DisplayName("o saldo atual de matrícula inexistente é recusado, não vira zero")
    void saldoAtualDeMatriculaInexistente() {
        when(funcionarios.findByMatricula("X")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servico.getSaldoAtual("X"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
    }

    @Test
    @DisplayName("erro inesperado ao calcular o saldo atual não vira zero silencioso")
    void saldoAtualNaoEscondeErroDeSistema() {
        funcionarioComCarga(40);
        RegistroPonto primeira = new RegistroPonto();
        primeira.setHoraMarcacao(
                LocalDateTime.of(LocalDate.now().minusDays(3), LocalTime.of(8, 0)));
        when(registros.findFirstByFuncionarioIdOrderByHoraMarcacaoAsc(ID))
                .thenReturn(Optional.of(primeira));
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any()))
                .thenThrow(new IllegalStateException("banco indisponível"));

        assertThatThrownBy(() -> servico.getSaldoAtual(MATRICULA))
                .isInstanceOf(IllegalStateException.class);
    }
}
