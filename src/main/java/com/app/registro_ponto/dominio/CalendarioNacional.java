package com.app.registro_ponto.dominio;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Feriados nacionais e pontos facultativos nacionais de um ano, calculados (#148). Os fixos vêm das
 * leis federais; os móveis dependem da Páscoa. Não é parecer jurídico: estaduais e municipais são
 * cadastrados por estabelecimento.
 */
public final class CalendarioNacional {

    /** Lei 14.759/2023, publicada em 22/12/2023: o 20 de novembro é nacional a partir de 2024. */
    static final int PRIMEIRO_ANO_DO_20_DE_NOVEMBRO = 2024;

    /** Dias antes ou depois da Páscoa de cada data móvel. */
    private static final int CARNAVAL_SEGUNDA = -48;

    private static final int CARNAVAL_TERCA = -47;
    private static final int QUARTA_DE_CINZAS = -46;
    private static final int PAIXAO_DE_CRISTO = -2;
    private static final int CORPUS_CHRISTI = 60;

    public enum Tipo {
        /** Não há trabalho esperado no dia. */
        FERIADO,
        /** Só aviso: o esperado do dia continua. */
        FACULTATIVO
    }

    public record Data(LocalDate data, String nome, Tipo tipo) {}

    private record Fixo(MonthDay dia, String nome) {}

    private static final List<Fixo> FIXOS =
            List.of(
                    new Fixo(MonthDay.of(1, 1), "Confraternização Universal"),
                    new Fixo(MonthDay.of(4, 21), "Tiradentes"),
                    new Fixo(MonthDay.of(5, 1), "Dia do Trabalho"),
                    new Fixo(MonthDay.of(9, 7), "Independência do Brasil"),
                    new Fixo(MonthDay.of(10, 12), "Nossa Senhora Aparecida"),
                    new Fixo(MonthDay.of(11, 2), "Finados"),
                    new Fixo(MonthDay.of(11, 15), "Proclamação da República"),
                    new Fixo(MonthDay.of(12, 25), "Natal"));

    private CalendarioNacional() {}

    /** Feriados e facultativos nacionais do ano, em ordem de data. */
    public static List<Data> doAno(int ano) {
        List<Data> datas = new ArrayList<>();
        FIXOS.forEach(f -> datas.add(new Data(f.dia().atYear(ano), f.nome(), Tipo.FERIADO)));
        if (ano >= PRIMEIRO_ANO_DO_20_DE_NOVEMBRO) {
            datas.add(
                    new Data(
                            LocalDate.of(ano, 11, 20),
                            "Dia Nacional de Zumbi e da Consciência Negra",
                            Tipo.FERIADO));
        }
        LocalDate pascoa = pascoa(ano);
        datas.add(new Data(pascoa.plusDays(PAIXAO_DE_CRISTO), "Paixão de Cristo", Tipo.FERIADO));
        datas.add(new Data(pascoa.plusDays(CARNAVAL_SEGUNDA), "Carnaval", Tipo.FACULTATIVO));
        datas.add(new Data(pascoa.plusDays(CARNAVAL_TERCA), "Carnaval", Tipo.FACULTATIVO));
        datas.add(
                new Data(
                        pascoa.plusDays(QUARTA_DE_CINZAS),
                        "Quarta-feira de Cinzas (até as 14h)",
                        Tipo.FACULTATIVO));
        datas.add(new Data(pascoa.plusDays(CORPUS_CHRISTI), "Corpus Christi", Tipo.FACULTATIVO));
        datas.sort(Comparator.comparing(Data::data));
        return datas;
    }

    /** Domingo de Páscoa no calendário gregoriano (algoritmo de Meeus/Jones/Butcher). */
    static LocalDate pascoa(int ano) {
        int a = ano % 19;
        int b = ano / 100;
        int c = ano % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int mes = (h + l - 7 * m + 114) / 31;
        int dia = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(ano, mes, dia);
    }
}
