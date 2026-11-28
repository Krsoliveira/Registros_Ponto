package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CalculoDaJornadaTest {

    /** Segunda-feira, 2 de novembro de 2026. */
    private static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 2);

    private static final LocalDate DOMINGO = SEGUNDA.plusDays(6);
    private static final Predicate<LocalDate> SEGUNDA_A_SEXTA =
            d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY;

    private static List<Vigencia> sempre(int carga) {
        return List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, carga));
    }

    @Test
    @DisplayName("sem troca de carga, a semana de segunda a domingo dá a própria carga semanal")
    void semanaCheia() {
        assertThat(CalculoDaJornada.horasEsperadas(sempre(44), SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(44.0);
        assertThat(CalculoDaJornada.horasEsperadas(sempre(40), SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(40.0);
    }

    @Test
    @DisplayName("sábado e domingo não têm esperado")
    void fimDeSemana() {
        assertThat(
                        CalculoDaJornada.horasEsperadas(
                                sempre(44), SEGUNDA.plusDays(5), DOMINGO, SEGUNDA_A_SEXTA))
                .isZero();
    }

    @Test
    @DisplayName("troca no meio da semana: cada dia usa a carga vigente naquele dia")
    void trocaNoMeioDaSemana() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, 40),
                        new Vigencia(SEGUNDA.plusDays(2), 20));

        // segunda e terça a 8 h; quarta, quinta e sexta a 4 h
        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(28.0);
    }

    @Test
    @DisplayName("a ordem em que as vigências chegam não muda o resultado")
    void ordemDasVigencias() {
        List<Vigencia> foraDeOrdem =
                List.of(
                        new Vigencia(SEGUNDA.plusDays(2), 20),
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, 40));

        assertThat(CalculoDaJornada.horasEsperadas(foraDeOrdem, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(28.0);
    }

    @Test
    @DisplayName("dia que não é útil pelo calendário (feriado) não tem esperado")
    void diaNaoUtilDoCalendario() {
        LocalDate feriado = SEGUNDA.plusDays(3);
        Predicate<LocalDate> semOFeriado = SEGUNDA_A_SEXTA.and(d -> !d.equals(feriado));

        assertThat(CalculoDaJornada.horasEsperadas(sempre(40), SEGUNDA, DOMINGO, semOFeriado))
                .isEqualTo(32.0);
    }

    @Test
    @DisplayName("antes da primeira vigência não há esperado")
    void antesDaPrimeiraVigencia() {
        List<Vigencia> desdeQuarta = List.of(new Vigencia(SEGUNDA.plusDays(2), 40));

        assertThat(CalculoDaJornada.horasEsperadas(desdeQuarta, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(24.0);
        assertThat(CalculoDaJornada.cargaEm(desdeQuarta, SEGUNDA)).isZero();
    }

    @Test
    @DisplayName("a carga de um dia é a da vigência mais recente que já começou")
    void cargaEm() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, 44),
                        new Vigencia(SEGUNDA, 40),
                        new Vigencia(SEGUNDA.plusDays(7), 30));

        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA.minusDays(1))).isEqualTo(44);
        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA)).isEqualTo(40);
        assertThat(CalculoDaJornada.cargaEm(vigencias, DOMINGO)).isEqualTo(40);
        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA.plusDays(7))).isEqualTo(30);
    }

    @Test
    @DisplayName("período de um dia só, com fim igual ao início")
    void umDia() {
        assertThat(CalculoDaJornada.horasEsperadas(sempre(44), SEGUNDA, SEGUNDA, SEGUNDA_A_SEXTA))
                .isEqualTo(8.8);
    }
}
