package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.GrupoCargo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CargoRepositorio extends JpaRepository<Cargo, Long> {

    Page<Cargo> findAllByOrderByGrupoAsc(Pageable pagina);

    Page<Cargo> findAllByGrupoOrderByTituloAsc(GrupoCargo grupo, Pageable pagina);

    boolean existsByGrupo(GrupoCargo grupo);

    Page<Cargo> findAllByAtivoTrueOrderByGrupoAsc(Pageable pagina);
}
