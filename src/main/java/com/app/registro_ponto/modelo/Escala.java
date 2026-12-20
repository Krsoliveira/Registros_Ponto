package com.app.registro_ponto.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalTime;

/**
 * Turno nomeado pelo RH, de um estabelecimento. Os quatro horários são copiados na declaração de
 * período.
 */
@Entity
@Table(name = "escala")
public class Escala {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "estabelecimento_id", nullable = false, updatable = false)
    private Long estabelecimentoId;

    @Column(nullable = false, length = 80)
    private String nome;

    @Column(nullable = false)
    private LocalTime entrada;

    @Column(name = "saida_intervalo", nullable = false)
    private LocalTime saidaIntervalo;

    @Column(name = "retorno_intervalo", nullable = false)
    private LocalTime retornoIntervalo;

    @Column(name = "saida_final", nullable = false)
    private LocalTime saidaFinal;

    @Column(nullable = false)
    private boolean ativa = true;

    protected Escala() {}

    public Escala(
            Long estabelecimentoId,
            String nome,
            LocalTime entrada,
            LocalTime saidaIntervalo,
            LocalTime retornoIntervalo,
            LocalTime saidaFinal) {
        this.estabelecimentoId = estabelecimentoId;
        this.nome = nome;
        this.entrada = entrada;
        this.saidaIntervalo = saidaIntervalo;
        this.retornoIntervalo = retornoIntervalo;
        this.saidaFinal = saidaFinal;
    }

    public Long getId() {
        return id;
    }

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public LocalTime getEntrada() {
        return entrada;
    }

    public void setEntrada(LocalTime entrada) {
        this.entrada = entrada;
    }

    public LocalTime getSaidaIntervalo() {
        return saidaIntervalo;
    }

    public void setSaidaIntervalo(LocalTime saidaIntervalo) {
        this.saidaIntervalo = saidaIntervalo;
    }

    public LocalTime getRetornoIntervalo() {
        return retornoIntervalo;
    }

    public void setRetornoIntervalo(LocalTime retornoIntervalo) {
        this.retornoIntervalo = retornoIntervalo;
    }

    public LocalTime getSaidaFinal() {
        return saidaFinal;
    }

    public void setSaidaFinal(LocalTime saidaFinal) {
        this.saidaFinal = saidaFinal;
    }

    /** Os dois trechos da escala somados, sem o intervalo. */
    public long minutosDeTrabalho() {
        return Duration.between(entrada, saidaIntervalo).toMinutes()
                + Duration.between(retornoIntervalo, saidaFinal).toMinutes();
    }

    public boolean isAtiva() {
        return ativa;
    }

    public void setAtiva(boolean ativa) {
        this.ativa = ativa;
    }
}
