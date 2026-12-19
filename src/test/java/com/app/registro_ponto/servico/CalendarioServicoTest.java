package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.modelo.Feriado;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CalendarioServicoTest {

    /** Semana de 16 a 22 de novembro de 2026: sexta, dia 20, é feriado nacional. */
    private static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 16);

    private static final LocalDate DOMINGO = SEGUNDA.plusDays(6);
    private static final LocalDate QUARTA = SEGUNDA.plusDays(2);
    private static final LocalDate QUINTA = SEGUNDA.plusDays(3);
    private static final LocalDate SEXTA = SEGUNDA.plusDays(4);
    private static final long MATRIZ = 1L;
    private static final long FILIAL = 2L;

    private FeriadoRepositorio feriados;
    private CalendarioServico servico;

    @BeforeEach
    void preparar() {
        feriados = mock(FeriadoRepositorio.class);
        servico = new CalendarioServico(feriados);
    }

    private static Feriado feriado(long estabelecimento, LocalDate data, Tipo tipo) {
        return new Feriado(estabelecimento, data, "Teste", tipo, Instant.EPOCH, "teste");
    }

    @Test
    @DisplayName("em lote: cada estabelecimento com os seus feriados, numa consulta só")
    void emLote() {
        when(feriados.ativosNoPeriodo(anyCollection(), any(), any()))
                .thenReturn(
                        List.of(
                                feriado(MATRIZ, QUARTA, Tipo.FERIADO),
                                feriado(FILIAL, QUINTA, Tipo.FACULTATIVO)));

        Map<Long, Predicate<LocalDate>> feriado =
                servico.feriadosDe(Arrays.asList(MATRIZ, FILIAL, null, MATRIZ), SEGUNDA, DOMINGO);

        verify(feriados, times(1)).ativosNoPeriodo(anyCollection(), any(), any());
        assertThat(feriado.get(MATRIZ).test(QUARTA)).isTrue();
        assertThat(feriado.get(FILIAL).test(QUARTA)).isFalse();
        // Facultativo não é feriado.
        assertThat(feriado.get(FILIAL).test(QUINTA)).isFalse();
        // 20/11 é nacional para todos, inclusive para quem não tem estabelecimento.
        assertThat(feriado.get(MATRIZ).test(SEXTA)).isTrue();
        assertThat(feriado.get(null).test(SEXTA)).isTrue();
        assertThat(feriado.get(null).test(QUARTA)).isFalse();
        // Fim de semana não é feriado: quem decide o dia de trabalho é a jornada.
        assertThat(feriado.get(null).test(DOMINGO)).isFalse();
    }

    @Test
    @DisplayName("sem estabelecimento, só os nacionais e nenhuma consulta ao banco")
    void semEstabelecimento() {
        Predicate<LocalDate> feriado = servico.feriadosDe((Long) null, SEGUNDA, DOMINGO);

        assertThat(feriado.test(SEGUNDA)).isFalse();
        assertThat(feriado.test(SEXTA)).isTrue();
        verify(feriados, never()).ativosNoPeriodo(anyLong(), any(), any());
    }

    @Test
    @DisplayName("as datas do período juntam nacionais e cadastrados, em ordem")
    void datasNoPeriodo() {
        when(feriados.ativosNoPeriodo(MATRIZ, SEGUNDA, DOMINGO))
                .thenReturn(List.of(feriado(MATRIZ, QUARTA, Tipo.FERIADO)));

        assertThat(servico.datasNoPeriodo(MATRIZ, SEGUNDA, DOMINGO))
                .extracting(CalendarioServico.DataDoCalendario::data)
                .containsExactly(QUARTA, SEXTA);
    }
}
