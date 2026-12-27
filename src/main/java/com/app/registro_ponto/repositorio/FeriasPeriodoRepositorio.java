package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.FeriasPeriodo;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface FeriasPeriodoRepositorio extends JpaRepository<FeriasPeriodo, Long> {
    @Query(
            """
            select f from FeriasPeriodo f left join fetch f.cancelamento
            where f.funcionarioId in :ids and f.inicio <= :fim and f.fim >= :inicio
            order by f.inicio desc
            """)
    List<FeriasPeriodo> noPeriodo(Collection<Long> ids, LocalDate inicio, LocalDate fim);

    @Query(
            """
            select f from FeriasPeriodo f left join fetch f.cancelamento
            where f.funcionarioId = :id order by f.inicio desc
            """)
    List<FeriasPeriodo> historico(Long id);

    @Query("select f from FeriasPeriodo f left join fetch f.cancelamento where f.id = :id")
    Optional<FeriasPeriodo> buscar(Long id);

    @Query("select f.funcionarioId from FeriasPeriodo f where f.id = :id")
    Optional<Long> funcionarioId(Long id);
}
