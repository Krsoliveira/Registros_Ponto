package com.app.registro_ponto.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import java.math.BigDecimal;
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
        return List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(carga)));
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
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(40)),
                        new Vigencia(SEGUNDA.plusDays(2), BigDecimal.valueOf(20)));

        // segunda e terça a 8 h; quarta, quinta e sexta a 4 h
        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(28.0);
    }

    @Test
    @DisplayName("a ordem em que as vigências chegam não muda o resultado")
    void ordemDasVigencias() {
        List<Vigencia> foraDeOrdem =
                List.of(
                        new Vigencia(SEGUNDA.plusDays(2), BigDecimal.valueOf(20)),
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(40)));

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
        List<Vigencia> desdeQuarta =
                List.of(new Vigencia(SEGUNDA.plusDays(2), BigDecimal.valueOf(40)));

        assertThat(CalculoDaJornada.horasEsperadas(desdeQuarta, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(24.0);
        assertThat(CalculoDaJornada.cargaEm(desdeQuarta, SEGUNDA)).isZero();
    }

    @Test
    @DisplayName("a carga de um dia é a da vigência mais recente que já começou")
    void cargaEm() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(44)),
                        new Vigencia(SEGUNDA, BigDecimal.valueOf(40)),
                        new Vigencia(SEGUNDA.plusDays(7), BigDecimal.valueOf(30)));

        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA.minusDays(1)))
                .isEqualByComparingTo("44");
        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA)).isEqualByComparingTo("40");
        assertThat(CalculoDaJornada.cargaEm(vigencias, DOMINGO)).isEqualByComparingTo("40");
        assertThat(CalculoDaJornada.cargaEm(vigencias, SEGUNDA.plusDays(7)))
                .isEqualByComparingTo("30");
    }

    @Test
    @DisplayName("período de um dia só, com fim igual ao início")
    void umDia() {
        assertThat(CalculoDaJornada.horasEsperadas(sempre(44), SEGUNDA, SEGUNDA, SEGUNDA_A_SEXTA))
                .isEqualTo(8.8);
    }

    @Test
    @DisplayName("carga com decimais: 42,5 horas numa semana de cinco dias úteis dá 42,5")
    void cargaComDecimais() {
        List<Vigencia> vigencias =
                List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, new BigDecimal("42.5")));

        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(42.5);
        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, SEGUNDA, SEGUNDA_A_SEXTA))
                .isEqualTo(8.5);
    }

    @Test
    @DisplayName("carga com duas casas: 37,75 horas (37h45) numa semana dá 37,75")
    void cargaComDuasCasas() {
        List<Vigencia> vigencias =
                List.of(new Vigencia(CalculoDaJornada.DESDE_SEMPRE, new BigDecimal("37.75")));

        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(37.75);
    }

    @Test
    @DisplayName("troca de carga no meio da semana soma cada dia com a carga da época (decimais)")
    void trocaComDecimaisNaSemana() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, new BigDecimal("42.5")),
                        new Vigencia(SEGUNDA.plusDays(2), new BigDecimal("40")));

        // segunda e terça: 2 x 8,5; quarta a sexta: 3 x 8
        assertThat(CalculoDaJornada.horasEsperadas(vigencias, SEGUNDA, DOMINGO, SEGUNDA_A_SEXTA))
                .isEqualTo(41.0);
    }

    @Test
    @DisplayName("paraResposta tira os zeros à direita: 44.00 vira 44 e 42.50 vira 42.5")
    void paraResposta() {
        assertThat(CalculoDaJornada.paraResposta(new BigDecimal("44.00")).toPlainString())
                .isEqualTo("44");
        assertThat(CalculoDaJornada.paraResposta(new BigDecimal("40")).toPlainString())
                .isEqualTo("40");
        assertThat(CalculoDaJornada.paraResposta(new BigDecimal("42.50")).toPlainString())
                .isEqualTo("42.5");
        assertThat(CalculoDaJornada.paraResposta(new BigDecimal("37.75")).toPlainString())
                .isEqualTo("37.75");
        assertThat(CalculoDaJornada.paraResposta(null)).isNull();
    }
}
