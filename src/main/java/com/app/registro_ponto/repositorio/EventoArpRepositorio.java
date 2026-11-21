package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.EventoArp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface EventoArpRepositorio extends JpaRepository<EventoArp, Long> {}
