package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Funcionario;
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
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface FuncionarioRepositorio extends JpaRepository<Funcionario, Long> {

    /** Quanto uma marcação espera outra do mesmo funcionário antes de desistir. */
    String PRAZO_DO_BLOQUEIO_MS = "5000";

    Optional<Funcionario> findByMatricula(String matricula);

    boolean existsByMatricula(String matricula);

    boolean existsByCpf(String cpf);

    long countByCargoId(Long cargoId);

    /** Quantos funcionários há em cada cargo da lista, numa consulta só (sem uma por cargo). */
    @Query(
            "SELECT f.cargo.id, COUNT(f) FROM Funcionario f WHERE f.cargo.id IN :cargoIds GROUP BY f.cargo.id")
    List<Object[]> contarPorCargo(Collection<Long> cargoIds);

    Optional<Funcionario> findByCpf(String cpf);

    /**
     * Busca já bloqueando a linha até o fim da transação. Serializa as marcações do mesmo
     * funcionário: sem isso, duas requisições simultâneas leem o mesmo estado do dia e as duas
     * passam na validação.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = PRAZO_DO_BLOQUEIO_MS))
    @Query("SELECT f FROM Funcionario f WHERE f.matricula = :matricula")
    Optional<Funcionario> findByMatriculaParaMarcar(String matricula);

    /** Como {@link #findByMatriculaParaMarcar}, pela chave: bloqueia a linha do funcionário. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = PRAZO_DO_BLOQUEIO_MS))
    @Query("SELECT f FROM Funcionario f WHERE f.id = :id")
    Optional<Funcionario> findByIdParaMarcar(Long id);

    /**
     * Busca por nome ou matrícula, página a página. O termo já vem em minúsculas e com {@code %},
     * {@code _} e {@code \\} escapados (ver {@code AuditoriaServico}).
     */
    @Query(
            "SELECT f FROM Funcionario f WHERE LOWER(f.nome) LIKE :termo ESCAPE '\\' "
                    + "OR LOWER(f.matricula) LIKE :termo ESCAPE '\\'")
    Page<Funcionario> buscarPorNomeOuMatricula(String termo, Pageable pagina);

    /** Uma página com o cargo já carregado (to-one: a paginação continua no banco). */
    @Query(
            value = "SELECT f FROM Funcionario f LEFT JOIN FETCH f.cargo",
            countQuery = "SELECT COUNT(f) FROM Funcionario f")
    Page<Funcionario> findAllComCargo(Pageable pagina);

    /** Como {@link #findAllComCargo}, só os ativos ou só os inativos. */
    @Query(
            value = "SELECT f FROM Funcionario f LEFT JOIN FETCH f.cargo WHERE f.ativo = :ativo",
            countQuery = "SELECT COUNT(f) FROM Funcionario f WHERE f.ativo = :ativo")
    Page<Funcionario> findComCargoPorSituacao(@Param("ativo") boolean ativo, Pageable pagina);
}
