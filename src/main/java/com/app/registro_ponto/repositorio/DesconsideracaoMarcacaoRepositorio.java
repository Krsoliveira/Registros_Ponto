package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.DesconsideracaoMarcacao;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface DesconsideracaoMarcacaoRepositorio
        extends JpaRepository<DesconsideracaoMarcacao, Long> {

    /** As desconsiderações das marcações originais dadas, para mostrar riscadas (uma consulta). */
    List<DesconsideracaoMarcacao> findByRegistroPontoIdIn(Collection<Long> registroPontoIds);

    /** As desconsiderações das inclusões dadas, para mostrar riscadas (uma consulta). */
    List<DesconsideracaoMarcacao> findByTratamentoIdIn(Collection<Long> tratamentoIds);

    boolean existsByRegistroPontoId(Long registroPontoId);

    boolean existsByTratamentoId(Long tratamentoId);

    /** A hora de cada marcação original desconsiderada do funcionário no período. */
    @Query(
            "select r.horaMarcacao from RegistroPonto r, DesconsideracaoMarcacao d"
                    + " where d.registroPontoId = r.id and r.funcionario.id = :funcionarioId"
                    + " and r.horaMarcacao between :inicio and :fim")
    List<LocalDateTime> horasDeRegistrosDesconsiderados(
            @Param("funcionarioId") Long funcionarioId,
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim);

    /** A hora de cada inclusão desconsiderada do funcionário no período. */
    @Query(
            "select t.horaDeclarada from TratamentoMarcacao t, DesconsideracaoMarcacao d"
                    + " where d.tratamentoId = t.id and t.funcionario.id = :funcionarioId"
                    + " and t.horaDeclarada between :inicio and :fim")
    List<LocalDateTime> horasDeInclusoesDesconsideradas(
            @Param("funcionarioId") Long funcionarioId,
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim);
}
