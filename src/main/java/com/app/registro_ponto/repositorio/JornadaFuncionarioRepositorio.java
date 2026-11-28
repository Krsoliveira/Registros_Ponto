package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.JornadaFuncionario;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JornadaFuncionarioRepositorio extends JpaRepository<JornadaFuncionario, Long> {

    List<JornadaFuncionario> findByFuncionarioIdOrderByVigenteDesdeAsc(Long funcionarioId);

    /** As vigências de vários funcionários numa consulta só (painel e listagens, sem N+1). */
    List<JornadaFuncionario> findByFuncionarioIdIn(Collection<Long> funcionarioIds);

    Optional<JornadaFuncionario> findByFuncionarioIdAndVigenteDesde(
            Long funcionarioId, LocalDate vigenteDesde);
}
