package com.app.registro_ponto.dominio;

import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Procura marcações incompletas: uma entrada que ficou sem a saída ou uma saída sem a entrada. O
 * esquecimento é a causa mais comum, e o cálculo de horas descarta esses trechos sem avisar; esta
 * análise só <b>sinaliza</b>, nunca bloqueia a marcação seguinte.
 *
 * <p>O dia é o dia civil da marcação, o mesmo que o cálculo de horas usa. O dia de hoje fica de
 * fora: o trabalhador pode estar no meio do expediente.
 */
public final class AnaliseDeMarcacoes {

    public enum Tipo {
        ENTRADA_SEM_SAIDA,
        SAIDA_SEM_ENTRADA
    }

    /** A parte de uma marcação que a análise precisa. */
    public record Marca(LocalDateTime hora, TipoMarcacao tipo) {}

    /** A marcação que ficou sem par. */
    public record Pendencia(LocalDate dia, Tipo tipo, LocalTime hora, TipoMarcacao marcacao) {}

    private AnaliseDeMarcacoes() {}

    public static List<Pendencia> pendenciasDosDiasFechados(List<Marca> marcas, LocalDate hoje) {
        Map<LocalDate, List<Marca>> porDia =
                marcas.stream()
                        .filter(m -> m.hora().toLocalDate().isBefore(hoje))
                        .collect(
                                Collectors.groupingBy(
                                        m -> m.hora().toLocalDate(),
                                        TreeMap::new,
                                        Collectors.toList()));
        List<Pendencia> pendencias = new ArrayList<>();
        porDia.forEach((dia, doDia) -> pendencias.addAll(pendenciasDoDia(dia, doDia, false)));
        return pendencias;
    }

    /**
     * O que já está incoerente num dia em curso: saída sem entrada e duas entradas seguidas. A
     * última entrada ainda sem saída não conta, porque o trabalhador pode estar no meio do
     * expediente.
     */
    public static List<Pendencia> incoerenciasDoDiaEmCurso(LocalDate dia, List<Marca> doDia) {
        return pendenciasDoDia(dia, doDia, true);
    }

    /**
     * Quantas marcações do dia estão sem par. Dia passado precisa fechar o par entrada/saída; hoje
     * o expediente pode estar em curso e só conta o que já está incoerente. É a medida de "o dia
     * piorou" da inclusão e do tratamento.
     */
    public static int quantasSemPar(LocalDate dia, LocalDate hoje, List<Marca> doDia) {
        if (dia.isBefore(hoje)) {
            return pendenciasDosDiasFechados(doDia, hoje).size();
        }
        return incoerenciasDoDiaEmCurso(dia, doDia).size();
    }

    private static List<Pendencia> pendenciasDoDia(
            LocalDate dia, List<Marca> doDia, boolean aceitaEntradaAbertaNoFim) {
        List<Marca> emOrdem = new ArrayList<>(doDia);
        emOrdem.sort(Comparator.comparing(Marca::hora));

        List<Pendencia> pendencias = new ArrayList<>();
        Marca entradaAberta = null;
        for (Marca marca : emOrdem) {
            if (marca.tipo().isEntrada()) {
                if (entradaAberta != null) {
                    pendencias.add(entradaSemSaida(dia, entradaAberta));
                }
                entradaAberta = marca;
            } else if (entradaAberta == null) {
                pendencias.add(
                        new Pendencia(
                                dia,
                                Tipo.SAIDA_SEM_ENTRADA,
                                marca.hora().toLocalTime(),
                                marca.tipo()));
            } else {
                entradaAberta = null;
            }
        }
        if (entradaAberta != null && !aceitaEntradaAbertaNoFim) {
            pendencias.add(entradaSemSaida(dia, entradaAberta));
        }
        return pendencias;
    }

    private static Pendencia entradaSemSaida(LocalDate dia, Marca entrada) {
        return new Pendencia(
                dia, Tipo.ENTRADA_SEM_SAIDA, entrada.hora().toLocalTime(), entrada.tipo());
    }
}
