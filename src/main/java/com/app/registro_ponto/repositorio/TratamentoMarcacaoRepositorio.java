package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.TratamentoMarcacao;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface TratamentoMarcacaoRepositorio extends JpaRepository<TratamentoMarcacao, Long> {

    boolean existsByFuncionarioIdAndHoraDeclaradaGreaterThanEqualAndHoraDeclaradaLessThan(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fimExclusivo);

    /** As inclusões do funcionário no período que contam: fora as desconsideradas (ADR-0010). */
    @Query(
            "select t from TratamentoMarcacao t where t.funcionario.id = :funcionarioId"
                    + " and t.horaDeclarada between :inicio and :fim and not exists"
                    + " (select 1 from DesconsideracaoMarcacao d where d.tratamentoId = t.id)"
                    + " order by t.horaDeclarada asc")
    List<TratamentoMarcacao> findEfetivasDoFuncionario(
            @Param("funcionarioId") Long funcionarioId,
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim);

    /** As inclusões do período que o RH desconsiderou: só para mostrar riscadas. */
    @Query(
            "select t from TratamentoMarcacao t where t.funcionario.id = :funcionarioId"
                    + " and t.horaDeclarada between :inicio and :fim and exists"
                    + " (select 1 from DesconsideracaoMarcacao d where d.tratamentoId = t.id)"
                    + " order by t.horaDeclarada asc")
    List<TratamentoMarcacao> findDesconsideradasDoFuncionario(
            @Param("funcionarioId") Long funcionarioId,
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim);

    /** As inclusões de todos no período que contam (painel do administrador). */
    @Query(
            "select t from TratamentoMarcacao t where t.horaDeclarada >= :desde"
                    + " and t.horaDeclarada <= :ate and not exists"
                    + " (select 1 from DesconsideracaoMarcacao d where d.tratamentoId = t.id)"
                    + " order by t.horaDeclarada asc")
    List<TratamentoMarcacao> findEfetivasDeTodos(
            @Param("desde") LocalDateTime desde, @Param("ate") LocalDateTime ate);

    Page<TratamentoMarcacao> findByFuncionarioIdAndHoraDeclaradaBetween(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim, Pageable pagina);

    Page<TratamentoMarcacao> findByFuncionarioIdOrderByHoraDeclaradaDescIdDesc(
            Long funcionarioId, Pageable pagina);

    /** A mais antiga do funcionário, desconsiderada ou não. */
    java.util.Optional<TratamentoMarcacao> findFirstByFuncionarioIdOrderByHoraDeclaradaAsc(
            Long funcionarioId);
}
