package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Usuario;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.stereotype.Repository;

@Repository
public interface UsuarioRepositorio extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByLogin(String login);

    boolean existsByLogin(String login);

    Page<Usuario> findByFuncionarioIsNull(Pageable pagina);

    Optional<Usuario> findByFuncionarioId(Long funcionarioId);

    List<Usuario> findByFuncionarioIdIn(Collection<Long> funcionarioIds);

    /**
     * Os administradores ativos, já bloqueados até o fim da transação e sempre na mesma ordem (sem
     * impasse entre duas requisições). Serializa quem desativa ou rebaixa administradores: sem
     * isso, dois administradores se desativando ao mesmo tempo passariam os dois na conferência.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query(
            "SELECT u FROM Usuario u WHERE u.perfil = com.app.registro_ponto.modelo.Usuario.Perfil.ADMIN"
                    + " AND u.ativo = true ORDER BY u.id")
    List<Usuario> administradoresAtivosBloqueados();
}
