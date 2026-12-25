package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Escala;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.stereotype.Repository;

@Repository
public interface EscalaRepositorio extends JpaRepository<Escala, Long> {

    List<Escala> findByEstabelecimentoIdAndAtivaTrueOrderByNomeAsc(Long estabelecimentoId);

    long countByEstabelecimentoIdAndAtivaTrue(Long estabelecimentoId);

    /** A escala ativa de um estabelecimento; a de outro estabelecimento não é devolvida. */
    Optional<Escala> findByIdAndEstabelecimentoIdAndAtivaTrue(Long id, Long estabelecimentoId);

    /**
     * Busca já bloqueando a linha até o fim da transação: dois RHs que editam a mesma escala se
     * enfileiram, e o "antes" gravado na trilha é sempre o estado que de fato foi substituído.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(
            @QueryHint(
                    name = "jakarta.persistence.lock.timeout",
                    value = FuncionarioRepositorio.PRAZO_DO_BLOQUEIO_MS))
    @Query("SELECT e FROM Escala e WHERE e.id = :id AND e.ativa = TRUE")
    Optional<Escala> findAtivaParaAlterar(Long id);

    boolean existsByEstabelecimentoIdAndNomeIgnoreCaseAndAtivaTrue(
            Long estabelecimentoId, String nome);

    boolean existsByEstabelecimentoIdAndNomeIgnoreCaseAndAtivaTrueAndIdNot(
            Long estabelecimentoId, String nome, Long id);
}
