package com.app.registro_ponto.modelo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;

/** Período original de férias. Cancelamentos são registros separados. */
@Entity
@Immutable
@Table(name = "ferias_periodo")
public class FeriasPeriodo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "funcionario_id", nullable = false)
    private Long funcionarioId;

    @Column(nullable = false)
    private LocalDate inicio;

    @Column(nullable = false)
    private LocalDate fim;

    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;

    @Column(name = "ator_id", nullable = false)
    private Long atorId;

    @OneToOne(mappedBy = "ferias", fetch = FetchType.LAZY)
    private FeriasCancelamento cancelamento;

    protected FeriasPeriodo() {}

    public FeriasPeriodo(
            Long funcionarioId, LocalDate inicio, LocalDate fim, Instant criadoEm, Long atorId) {
        this.funcionarioId = funcionarioId;
        this.inicio = inicio;
        this.fim = fim;
        this.criadoEm = criadoEm;
        this.atorId = atorId;
    }

    public Long getId() {
        return id;
    }

    public Long getFuncionarioId() {
        return funcionarioId;
    }

    public LocalDate getInicio() {
        return inicio;
    }

    public LocalDate getFim() {
        return fim;
    }

    public Instant getCriadoEm() {
        return criadoEm;
    }

    public FeriasCancelamento getCancelamento() {
        return cancelamento;
    }

    /** Último dia efetivo, inclusive. Pode ficar anterior ao início se cancelado antes. */
    public LocalDate fimEfetivo() {
        return cancelamento == null || cancelamento.getEfetivoDesde().isAfter(fim)
                ? fim
                : cancelamento.getEfetivoDesde().minusDays(1);
    }

    public boolean contem(LocalDate dia) {
        return !dia.isBefore(inicio) && !dia.isAfter(fimEfetivo());
    }

    public boolean sobrepoe(LocalDate de, LocalDate ate) {
        return !fimEfetivo().isBefore(inicio) && !fimEfetivo().isBefore(de) && !inicio.isAfter(ate);
    }
}
