package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.JornadaFuncionario;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JornadaServicoPrimeiroDiaTest {

    private static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 2);
    private static final LocalDate DOMINGO = SEGUNDA.plusDays(6);

    @Mock private JornadaFuncionarioRepositorio jornadas;
    @Mock private CalendarioServico calendario;

    private JornadaServico servico;

    @BeforeEach
    void setUp() {
        Clock relogio =
                Clock.fixed(
                        SEGUNDA.atStartOfDay(ZoneId.of("America/Sao_Paulo")).toInstant(),
                        ZoneId.of("America/Sao_Paulo"));
        servico = new JornadaServico(jornadas, calendario, relogio);
        Predicate<LocalDate> segASexta =
                d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;
        lenient()
                .when(calendario.diasDeTrabalho(nullable(Long.class), any(), any()))
                .thenReturn(segASexta);
    }

    @Test
    @DisplayName("perto da meia-noite o padrão é o dia do fuso da aplicação, não o de UTC (#168)")
    void padraoNoFusoDaAplicacao() {
        // 00:30 UTC do dia 17 ainda é 21:30 do dia 16 em São Paulo.
        Clock noite =
                Clock.fixed(
                        java.time.Instant.parse("2026-12-17T00:30:00Z"),
                        ZoneId.of("America/Sao_Paulo"));

        LocalDate padrao =
                new JornadaServico(jornadas, calendario, noite).validarPrimeiroDia(null, true);

        assertThat(padrao).isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    @DisplayName("CA-01: admissão na quarta → 26,4 h esperadas na semana (44 h)")
    void admissaoNaQuarta() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(2));
        vigencia44(f);
        assertThat(servico.horasEsperadas(f, SEGUNDA, DOMINGO)).isEqualTo(26.4);
    }

    @Test
    @DisplayName("CA-02: admissão na sexta → 8,8 h esperadas na semana (44 h)")
    void admissaoNaSexta() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(4));
        vigencia44(f);
        assertThat(servico.horasEsperadas(f, SEGUNDA, DOMINGO)).isEqualTo(8.8);
    }

    @Test
    @DisplayName("CA-03: dias antes do primeiro dia não entram no esperado")
    void diasAnterioresZerados() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(2));
        vigencia44(f);
        assertThat(servico.horasEsperadas(f, SEGUNDA, SEGUNDA.plusDays(1))).isZero();
    }

    @Test
    @DisplayName("feriado na semana de admissão: quarta + sexta feriada → 17,6 h (2 dias úteis)")
    void feriadoNaSemanaDeAdmissao() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(2));
        vigencia44(f);
        Predicate<LocalDate> semASextaFeriada =
                d ->
                        d.getDayOfWeek() != DayOfWeek.SATURDAY
                                && d.getDayOfWeek() != DayOfWeek.SUNDAY
                                && !d.equals(SEGUNDA.plusDays(4));
        when(calendario.diasDeTrabalho(nullable(Long.class), any(), any()))
                .thenReturn(semASextaFeriada);

        assertThat(servico.horasEsperadas(f, SEGUNDA, DOMINGO)).isEqualTo(17.6);
    }

    @Test
    @DisplayName("legado (desde sempre): a semana inteira conta, 44 h")
    void legadoContaASemanaInteira() {
        Funcionario f = funcionarioComPrimeiroDia(CalculoDaJornada.DESDE_SEMPRE);
        vigencia44(f);

        assertThat(servico.horasEsperadas(f, SEGUNDA, DOMINGO)).isEqualTo(44.0);
    }

    @Test
    @DisplayName("primeiro dia é o último do período: só esse dia conta, 8,8 h")
    void primeiroDiaIgualAoFimDoPeriodo() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(4));
        vigencia44(f);

        assertThat(servico.horasEsperadas(f, SEGUNDA, SEGUNDA.plusDays(4))).isEqualTo(8.8);
    }

    @Test
    @DisplayName("período que cruza a admissão: só os dias úteis a partir dela contam")
    void periodoQueCruzaAAdmissao() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(7));
        vigencia44(f);

        assertThat(servico.horasEsperadas(f, SEGUNDA, SEGUNDA.plusDays(13))).isEqualTo(44.0);
    }

    @Test
    @DisplayName("o predicado de dias de trabalho exclui os dias antes do primeiro dia")
    void predicadoExcluiOsDiasAnteriores() {
        Funcionario f = funcionarioComPrimeiroDia(SEGUNDA.plusDays(2));

        Predicate<LocalDate> dias = servico.diasDeTrabalho(f, SEGUNDA, DOMINGO);

        assertThat(dias.test(SEGUNDA.plusDays(1))).isFalse();
        assertThat(dias.test(SEGUNDA.plusDays(2))).isTrue();
        assertThat(dias.test(DOMINGO)).isFalse();
    }

    private void vigencia44(Funcionario f) {
        when(jornadas.findByFuncionarioIdOrderByVigenteDesdeAsc(f.getId()))
                .thenReturn(
                        List.of(
                                new JornadaFuncionario(
                                        f.getId(),
                                        BigDecimal.valueOf(44),
                                        CalculoDaJornada.DESDE_SEMPRE,
                                        Instant.EPOCH,
                                        "teste")));
    }

    private static Funcionario funcionarioComPrimeiroDia(LocalDate primeiro) {
        Funcionario f = new Funcionario();
        f.setId(1L);
        f.setCargaHorariaSemanal(BigDecimal.valueOf(44));
        f.setPrimeiroDiaDeTrabalho(primeiro);
        return f;
    }
}
