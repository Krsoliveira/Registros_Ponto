package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Feriado;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeriadoRepositorio extends JpaRepository<Feriado, Long> {

    @Query(
            "SELECT f FROM Feriado f WHERE f.estabelecimentoId = :estabelecimentoId"
                    + " AND f.removidoEm IS NULL AND f.data BETWEEN :inicio AND :fim ORDER BY f.data")
    List<Feriado> ativosNoPeriodo(
            @Param("estabelecimentoId") Long estabelecimentoId,
            @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);

    /** Os feriados de vários estabelecimentos numa consulta só (painel do administrador). */
    @Query(
            "SELECT f FROM Feriado f WHERE f.estabelecimentoId IN :estabelecimentoIds"
                    + " AND f.removidoEm IS NULL AND f.data BETWEEN :inicio AND :fim")
    List<Feriado> ativosNoPeriodo(
            @Param("estabelecimentoIds") Collection<Long> estabelecimentoIds,
            @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim);
}
