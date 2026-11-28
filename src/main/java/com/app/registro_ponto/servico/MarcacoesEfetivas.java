package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O único lugar que junta as marcações originais do REP com as que o funcionário incluiu depois.
 * Todo cálculo de horas (banco de horas, dashboard, resumo, pendências) passa por aqui, para a
 * regra não se espalhar. Sem nenhuma inclusão, o resultado é exatamente o das marcações originais.
 *
 * <p>Na mesma hora, a marcação original vem antes da incluída. A origem nunca se perde: cada item
 * diz, em {@link Marcacao#incluida()}, de onde veio.
 */
@Service
public class MarcacoesEfetivas {

    private static final Comparator<Marcacao> POR_HORA =
            Comparator.comparing(Marcacao::getHoraMarcacao).thenComparing(Marcacao::incluida);

    private final RegistroPontoRepositorio registros;
    private final TratamentoMarcacaoRepositorio tratamentos;

    public MarcacoesEfetivas(
            RegistroPontoRepositorio registros, TratamentoMarcacaoRepositorio tratamentos) {
        this.registros = registros;
        this.tratamentos = tratamentos;
    }

    /** As marcações de um funcionário no período, em ordem de hora, originais e incluídas. */
    @Transactional(readOnly = true)
    public List<Marcacao> doFuncionario(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim) {
        List<RegistroPonto> originais =
                registros.findByFuncionarioIdAndHoraMarcacaoBetweenOrderByHoraMarcacaoAsc(
                        funcionarioId, inicio, fim);
        return juntar(
                originais,
                tratamentos.findByFuncionarioIdAndHoraDeclaradaBetweenOrderByHoraDeclaradaAsc(
                        funcionarioId, inicio, fim));
    }

    /** As marcações de todos os funcionários no período (painel do administrador). */
    @Transactional(readOnly = true)
    public List<Marcacao> detodos(LocalDateTime desde, LocalDateTime ate) {
        return juntar(
                registros.findAllByPeriodo(desde, ate), tratamentos.findAllByPeriodo(desde, ate));
    }

    /** Junta originais já carregadas com as inclusões, sem mexer nas listas de entrada. */
    static List<Marcacao> juntar(
            List<? extends Marcacao> originais, List<? extends Marcacao> incluidas) {
        List<Marcacao> todas = new ArrayList<>(originais.size() + incluidas.size());
        todas.addAll(originais);
        todas.addAll(incluidas);
        todas.sort(POR_HORA);
        return todas;
    }
}
