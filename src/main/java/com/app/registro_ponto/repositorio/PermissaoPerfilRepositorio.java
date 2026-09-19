package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.PermissaoPerfil;
import com.app.registro_ponto.modelo.RecursoPermissao;
import com.app.registro_ponto.modelo.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PermissaoPerfilRepositorio extends JpaRepository<PermissaoPerfil, Long> {

    List<PermissaoPerfil> findByRecurso(RecursoPermissao recurso);

    Optional<PermissaoPerfil> findByRecursoAndPerfil(RecursoPermissao recurso, Usuario.Perfil perfil);

    boolean existsByRecursoAndPerfilAndPermitidoTrue(RecursoPermissao recurso, Usuario.Perfil perfil);

    List<PermissaoPerfil> findByPerfilAndPermitidoTrue(Usuario.Perfil perfil);
}
