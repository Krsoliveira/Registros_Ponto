package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha.MotivoDeEncerramento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SolicitacaoRecuperacaoSenhaRepositorio
        extends JpaRepository<SolicitacaoRecuperacaoSenha, Long> {

    Optional<SolicitacaoRecuperacaoSenha> findByUsuarioIdAndEncerradoEmIsNull(Long usuarioId);

    /**
     * Abre o pedido ou ressalta o pendente, num só comando: duas requisições simultâneas do mesmo
     * login não disputam o índice único (que daria 500 só quando a conta existe).
     */
    @Modifying
    @Query(
            value =
                    "INSERT INTO solicitacao_recuperacao_senha (usuario_id, solicitado_em)"
                            + " VALUES (:usuarioId, :agora)"
                            + " ON CONFLICT (usuario_id) WHERE encerrado_em IS NULL"
                            + " DO UPDATE SET solicitado_em = EXCLUDED.solicitado_em",
            nativeQuery = true)
    void abrirOuRessaltar(@Param("usuarioId") Long usuarioId, @Param("agora") Instant agora);

    /** Encerra só se ainda estiver pendente: o primeiro encerramento vence, o motivo não muda. */
    @Modifying
    @Query(
            "UPDATE SolicitacaoRecuperacaoSenha s SET s.encerradoEm = :quando,"
                    + " s.motivoDeEncerramento = :motivo, s.encerradoPor = :por"
                    + " WHERE s.id = :id AND s.encerradoEm IS NULL")
    int encerrarSePendente(
            @Param("id") Long id,
            @Param("quando") Instant quando,
            @Param("motivo") MotivoDeEncerramento motivo,
            @Param("por") Usuario por);

    Optional<SolicitacaoRecuperacaoSenha> findByIdAndEncerradoEmIsNull(Long id);

    /**
     * Os pendentes dos perfis pedidos, do mais recente ao mais antigo, com o usuário já carregado.
     */
    @Query(
            "SELECT s FROM SolicitacaoRecuperacaoSenha s JOIN FETCH s.usuario u"
                    + " LEFT JOIN FETCH u.funcionario"
                    + " WHERE s.encerradoEm IS NULL AND u.perfil IN :perfis"
                    + " ORDER BY s.solicitadoEm DESC")
    List<SolicitacaoRecuperacaoSenha> pendentesDosPerfis(
            @Param("perfis") Collection<Perfil> perfis, Pageable limite);
}
