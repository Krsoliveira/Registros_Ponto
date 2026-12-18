package com.app.registro_ponto.modelo;

import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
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
import java.time.LocalDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Marcação que o funcionário incluiu para o que esqueceu de bater (tratamento, RN-08). Só nasce e
 * só é lida: o banco recusa alterar ou apagar (gatilho e permissão do papel da aplicação). A
 * marcação original nunca muda e esta não entra na cadeia de hash do REP.
 */
@Entity
@Immutable
@Table(name = "tratamento_marcacao")
public class TratamentoMarcacao implements Marcacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "funcionario_id", nullable = false)
    private Funcionario funcionario;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "estabelecimento_id", nullable = false)
    private Estabelecimento estabelecimento;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_marcacao", nullable = false, length = 30)
    private TipoMarcacao tipoMarcacao;

    @Column(name = "instante_declarado", nullable = false)
    private Instant instanteDeclarado;

    @Column(name = "fuso_minutos", nullable = false)
    private Short fusoMinutos;

    @Column(name = "hora_declarada", nullable = false)
    private LocalDateTime horaDeclarada;

    @Column(nullable = false, length = 500)
    private String justificativa;

    @Column(name = "instante_registro", nullable = false)
    private Instant instanteRegistro;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ator_usuario_id", nullable = false)
    private Usuario ator;

    @Column(name = "ator_login", nullable = false)
    private String atorLogin;

    /** Liga a inclusão ao pedido do RH que a fez (nulo na inclusão do próprio funcionário). */
    @Column(name = "pedido_id")
    private UUID pedidoId;

    protected TratamentoMarcacao() {}

    public TratamentoMarcacao(
            Funcionario funcionario,
            Estabelecimento estabelecimento,
            TipoMarcacao tipoMarcacao,
            Instant instanteDeclarado,
            short fusoMinutos,
            LocalDateTime horaDeclarada,
            String justificativa,
            Instant instanteRegistro,
            Usuario ator) {
        this(
                funcionario,
                estabelecimento,
                tipoMarcacao,
                instanteDeclarado,
                fusoMinutos,
                horaDeclarada,
                justificativa,
                instanteRegistro,
                ator,
                null);
    }

    public TratamentoMarcacao(
            Funcionario funcionario,
            Estabelecimento estabelecimento,
            TipoMarcacao tipoMarcacao,
            Instant instanteDeclarado,
            short fusoMinutos,
            LocalDateTime horaDeclarada,
            String justificativa,
            Instant instanteRegistro,
            Usuario ator,
            UUID pedidoId) {
        this.pedidoId = pedidoId;
        this.funcionario = funcionario;
        this.estabelecimento = estabelecimento;
        this.tipoMarcacao = tipoMarcacao;
        this.instanteDeclarado = instanteDeclarado;
        this.fusoMinutos = fusoMinutos;
        this.horaDeclarada = horaDeclarada;
        this.justificativa = justificativa;
        this.instanteRegistro = instanteRegistro;
        this.ator = ator;
        this.atorLogin = ator.getLogin();
    }

    public UUID getPedidoId() {
        return pedidoId;
    }

    public Long getId() {
        return id;
    }

    public Funcionario getFuncionario() {
        return funcionario;
    }

    public Estabelecimento getEstabelecimento() {
        return estabelecimento;
    }

    @Override
    public Long idDoFuncionario() {
        return funcionario.getId();
    }

    @Override
    public TipoMarcacao getTipoMarcacao() {
        return tipoMarcacao;
    }

    @Override
    public LocalDateTime getHoraMarcacao() {
        return horaDeclarada;
    }

    @Override
    public boolean incluida() {
        return true;
    }

    public Instant getInstanteDeclarado() {
        return instanteDeclarado;
    }

    public Short getFusoMinutos() {
        return fusoMinutos;
    }

    public String getJustificativa() {
        return justificativa;
    }

    public Instant getInstanteRegistro() {
        return instanteRegistro;
    }

    public Usuario getAtor() {
        return ator;
    }

    public String getAtorLogin() {
        return atorLogin;
    }
}
