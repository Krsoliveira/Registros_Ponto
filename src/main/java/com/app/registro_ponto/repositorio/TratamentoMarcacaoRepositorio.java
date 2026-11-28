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

    List<TratamentoMarcacao> findByFuncionarioIdAndHoraDeclaradaBetweenOrderByHoraDeclaradaAsc(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim);

    /** Todas as inclusões do período, de todos os funcionários (painel do administrador). */
    @Query(
            "select t from TratamentoMarcacao t where t.horaDeclarada >= :desde"
                    + " and t.horaDeclarada <= :ate order by t.horaDeclarada asc")
    List<TratamentoMarcacao> findAllByPeriodo(
            @Param("desde") LocalDateTime desde, @Param("ate") LocalDateTime ate);

    Page<TratamentoMarcacao> findByFuncionarioIdAndHoraDeclaradaBetween(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim, Pageable pagina);

    Page<TratamentoMarcacao> findByFuncionarioIdOrderByHoraDeclaradaDescIdDesc(
            Long funcionarioId, Pageable pagina);
}
