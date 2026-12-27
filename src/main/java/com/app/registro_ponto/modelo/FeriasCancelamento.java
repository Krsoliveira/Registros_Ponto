package com.app.registro_ponto.modelo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;

/** O cancelamento preserva o período original e os dias anteriores à data efetiva. */
@Entity
@Immutable
@Table(name = "ferias_cancelamento")
public class FeriasCancelamento {
    public enum Motivo {
        CANCELAMENTO_ADMINISTRATIVO,
        RETORNO_ANTECIPADO,
        CORRECAO_CADASTRAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ferias_id", nullable = false, unique = true)
    private FeriasPeriodo ferias;

    @Column(name = "efetivo_desde", nullable = false)
    private LocalDate efetivoDesde;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Motivo motivo;

    @Column(name = "registrado_em", nullable = false)
    private Instant registradoEm;

    @Column(name = "ator_id", nullable = false)
    private Long atorId;

    protected FeriasCancelamento() {}

    public FeriasCancelamento(
            FeriasPeriodo ferias,
            LocalDate efetivoDesde,
            Motivo motivo,
            Instant registradoEm,
            Long atorId) {
        this.ferias = ferias;
        this.efetivoDesde = efetivoDesde;
        this.motivo = motivo;
        this.registradoEm = registradoEm;
        this.atorId = atorId;
    }

    public LocalDate getEfetivoDesde() {
        return efetivoDesde;
    }

    public Motivo getMotivo() {
        return motivo;
    }
}
