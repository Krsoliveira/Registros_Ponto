package com.app.registro_ponto.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Uma marcação desconsiderada pelo RH (ADR-0010): a original, ou uma inclusão, continua gravada e
 * intacta, e esta linha diz que ela deixa de contar. Só nasce e só é lida: o banco recusa alterar
 * ou apagar (gatilho e permissão do papel da aplicação). O alvo é a marcação original ({@code
 * registroPontoId}) ou a inclusão ({@code tratamentoId}), nunca as duas.
 */
@Entity
@Immutable
@Table(name = "desconsideracao_marcacao")
public class DesconsideracaoMarcacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "funcionario_id", nullable = false)
    private Funcionario funcionario;

    /** O pedido do RH; a inclusão que substitui a marcação leva o mesmo. */
    @Column(name = "pedido_id", nullable = false)
    private UUID pedidoId;

    @Column(name = "registro_ponto_id")
    private Long registroPontoId;

    @Column(name = "tratamento_id")
    private Long tratamentoId;

    @Column(nullable = false, length = 500)
    private String motivo;

    @Column(name = "instante_registro", nullable = false)
    private Instant instanteRegistro;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ator_usuario_id", nullable = false)
    private Usuario ator;

    @Column(name = "ator_login", nullable = false)
    private String atorLogin;

    protected DesconsideracaoMarcacao() {}

    public DesconsideracaoMarcacao(
            Funcionario funcionario,
            UUID pedidoId,
            OrigemDaMarcacao origem,
            Long marcacaoId,
            String motivo,
            Instant instanteRegistro,
            Usuario ator) {
        this.funcionario = funcionario;
        this.pedidoId = pedidoId;
        this.registroPontoId = origem == OrigemDaMarcacao.REGISTRO ? marcacaoId : null;
        this.tratamentoId = origem == OrigemDaMarcacao.INCLUSAO ? marcacaoId : null;
        this.motivo = motivo;
        this.instanteRegistro = instanteRegistro;
        this.ator = ator;
        this.atorLogin = ator.getLogin();
    }

    public Long getId() {
        return id;
    }

    public UUID getPedidoId() {
        return pedidoId;
    }

    public Long getRegistroPontoId() {
        return registroPontoId;
    }

    public Long getTratamentoId() {
        return tratamentoId;
    }

    public String getMotivo() {
        return motivo;
    }

    public Instant getInstanteRegistro() {
        return instanteRegistro;
    }

    public String getAtorLogin() {
        return atorLogin;
    }
}
