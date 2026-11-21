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
import org.hibernate.annotations.Immutable;

/**
 * Evento da trilha: só nasce e só é lido. O banco recusa alterar ou apagar (gatilho e permissão do
 * papel da aplicação). Guarda quem, quando e de quem, mais um resumo; nunca coordenada nem IP.
 */
@Entity
@Immutable
@Table(name = "evento_arp")
public class EventoArp {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private TipoEvento tipo;

    @Column(nullable = false)
    private Instant instante;

    @Column(name = "fuso_minutos", nullable = false)
    private Short fusoMinutos;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ator_usuario_id", nullable = false)
    private Usuario ator;

    @Column(name = "ator_login", nullable = false)
    private String atorLogin;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "funcionario_id")
    private Funcionario funcionario;

    @Column(name = "cpf_afetado", length = 11)
    private String cpfAfetado;

    @Column(nullable = false, length = 500)
    private String detalhe;

    protected EventoArp() {}

    public EventoArp(
            TipoEvento tipo,
            Instant instante,
            short fusoMinutos,
            Usuario ator,
            Funcionario funcionario,
            String detalhe) {
        this.tipo = tipo;
        this.instante = instante;
        this.fusoMinutos = fusoMinutos;
        this.ator = ator;
        this.atorLogin = ator.getLogin();
        this.funcionario = funcionario;
        this.cpfAfetado = funcionario == null ? null : funcionario.getCpf();
        this.detalhe = detalhe;
    }

    public Long getId() {
        return id;
    }

    public TipoEvento getTipo() {
        return tipo;
    }

    public Instant getInstante() {
        return instante;
    }

    public Short getFusoMinutos() {
        return fusoMinutos;
    }

    public Usuario getAtor() {
        return ator;
    }

    public String getAtorLogin() {
        return atorLogin;
    }

    public Funcionario getFuncionario() {
        return funcionario;
    }

    public String getCpfAfetado() {
        return cpfAfetado;
    }

    public String getDetalhe() {
        return detalhe;
    }
}
