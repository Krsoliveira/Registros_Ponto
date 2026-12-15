package com.app.registro_ponto.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Pedido "Esqueci minha senha": fica pendente até o RH atender ou o motivo deixar de existir. A
 * escrita é feita por comandos atômicos do repositório (abrir ou ressaltar, encerrar se pendente),
 * então a entidade só lê: um encerramento nunca é desfeito por uma gravação atrasada.
 */
@Entity
@Table(name = "solicitacao_recuperacao_senha")
public class SolicitacaoRecuperacaoSenha {

    /** Como o pedido terminou; só o primeiro motivo muda a senha. */
    public enum MotivoDeEncerramento {
        SENHA_REDEFINIDA_PELO_RH,
        SENHA_TROCADA_PELO_USUARIO,
        /** A pessoa lembrou a senha e entrou antes de o RH atender: nada é redefinido. */
        LEMBROU_A_SENHA,
        DISPENSADO_PELO_RH
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "solicitado_em", nullable = false)
    private Instant solicitadoEm;

    @Column(name = "encerrado_em")
    private Instant encerradoEm;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo_encerramento", length = 40)
    private MotivoDeEncerramento motivoDeEncerramento;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "encerrado_por_usuario_id")
    private Usuario encerradoPor;

    protected SolicitacaoRecuperacaoSenha() {}

    public Long getId() {
        return id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public Instant getSolicitadoEm() {
        return solicitadoEm;
    }

    public Instant getEncerradoEm() {
        return encerradoEm;
    }

    public MotivoDeEncerramento getMotivoDeEncerramento() {
        return motivoDeEncerramento;
    }

    /** Quem encerrou, quando foi uma pessoa do RH; nulo quando a própria pessoa resolveu. */
    public Usuario getEncerradoPor() {
        return encerradoPor;
    }
}
