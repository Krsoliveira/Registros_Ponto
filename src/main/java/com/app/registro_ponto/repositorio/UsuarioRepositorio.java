package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Usuario;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UsuarioRepositorio extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByLogin(String login);

    boolean existsByLogin(String login);

    Optional<Usuario> findByFuncionarioId(Long funcionarioId);

    List<Usuario> findByFuncionarioIdIn(Collection<Long> funcionarioIds);
}
