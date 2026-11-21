package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.Estabelecimento;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.stereotype.Repository;

@Repository
public interface EstabelecimentoRepositorio extends JpaRepository<Estabelecimento, Long> {

    Optional<Estabelecimento> findByDocumento(String documento);

    List<Estabelecimento> findByAtivoTrueOrderByNomeAsc(Pageable pagina);

    /**
     * Busca já bloqueando a linha até o fim da transação: é o que serializa o NSR do
     * estabelecimento. Ordem de bloqueio fixa: primeiro o funcionário, depois o estabelecimento.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(
            @QueryHint(
                    name = "jakarta.persistence.lock.timeout",
                    value = FuncionarioRepositorio.PRAZO_DO_BLOQUEIO_MS))
    @Query("SELECT e FROM Estabelecimento e WHERE e.id = :id")
    Optional<Estabelecimento> findByIdParaMarcar(Long id);
}
