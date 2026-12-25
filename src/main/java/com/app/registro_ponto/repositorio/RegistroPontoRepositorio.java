package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.RegistroPonto;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface RegistroPontoRepositorio extends JpaRepository<RegistroPonto, Long> {

    boolean existsByFuncionarioIdAndHoraMarcacaoGreaterThanEqualAndHoraMarcacaoLessThan(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fimExclusivo);

    List<RegistroPonto> findByFuncionarioIdOrderByHoraMarcacaoDesc(Long funcionarioId);

    /** Uma página do histórico do funcionário; a ordem vem do {@code Pageable}. */
    Page<RegistroPonto> findByFuncionarioId(Long funcionarioId, Pageable pagina);

    /** Cadeia do estabelecimento em ordem de NSR, por lote (nunca a tabela inteira). */
    List<RegistroPonto> findByEstabelecimentoIdAndNsrGreaterThanOrderByNsrAsc(
            Long estabelecimentoId, long nsr, Pageable pagina);

    /** Uma página das marcações do funcionário no período; a ordem vem do {@code Pageable}. */
    Page<RegistroPonto> findByFuncionarioIdAndHoraMarcacaoBetween(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim, Pageable pagina);

    /** As marcações do funcionário no período que contam: fora as desconsideradas (ADR-0010). */
    @Query(
            """
                SELECT r FROM RegistroPonto r
                WHERE r.funcionario.id = :funcionarioId
                AND r.horaMarcacao BETWEEN :inicio AND :fim
                AND NOT EXISTS (
                    SELECT 1 FROM DesconsideracaoMarcacao d WHERE d.registroPontoId = r.id)
                ORDER BY r.horaMarcacao ASC
            """)
    List<RegistroPonto> findEfetivasDoFuncionario(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim);

    /** As do período que o RH desconsiderou: só para mostrar riscadas, nunca para calcular. */
    @Query(
            """
                SELECT r FROM RegistroPonto r
                WHERE r.funcionario.id = :funcionarioId
                AND r.horaMarcacao BETWEEN :inicio AND :fim
                AND EXISTS (
                    SELECT 1 FROM DesconsideracaoMarcacao d WHERE d.registroPontoId = r.id)
                ORDER BY r.horaMarcacao ASC
            """)
    List<RegistroPonto> findDesconsideradasDoFuncionario(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim);

    List<RegistroPonto> findByFuncionarioIdAndHoraMarcacaoBetweenOrderByHoraMarcacaoDesc(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim);

    /** As marcações de todos no período que contam, já com o funcionário (sem N+1). */
    @Query(
            """
                SELECT r FROM RegistroPonto r JOIN FETCH r.funcionario
                WHERE r.horaMarcacao BETWEEN :inicio AND :fim
                AND NOT EXISTS (
                    SELECT 1 FROM DesconsideracaoMarcacao d WHERE d.registroPontoId = r.id)
                ORDER BY r.horaMarcacao DESC
            """)
    List<RegistroPonto> findEfetivasDeTodos(LocalDateTime inicio, LocalDateTime fim);

    @Query(
            """
                SELECT r FROM RegistroPonto r
                WHERE r.funcionario.id = :funcionarioId
                AND r.horaMarcacao = (
                    SELECT MAX(r2.horaMarcacao) FROM RegistroPonto r2
                    WHERE r2.funcionario.id = :funcionarioId
                    AND r2.horaMarcacao BETWEEN :inicio AND :fim
                )
            """)
    Optional<RegistroPonto> findUltimaMarcacaoDoDia(
            Long funcionarioId, LocalDateTime inicio, LocalDateTime fim);

    /** A mais antiga do funcionário, desconsiderada ou não. */
    java.util.Optional<RegistroPonto> findFirstByFuncionarioIdOrderByHoraMarcacaoAsc(
            Long funcionarioId);
}
