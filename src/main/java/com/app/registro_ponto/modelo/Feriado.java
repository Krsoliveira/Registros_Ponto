package com.app.registro_ponto.modelo;

import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Feriado ou ponto facultativo cadastrado para um estabelecimento (estadual, municipal...) (#148).
 */
@Entity
@Table(name = "feriado")
public class Feriado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "estabelecimento_id", nullable = false)
    private Long estabelecimentoId;

    @Column(nullable = false)
    private LocalDate data;

    @Column(nullable = false, length = 120)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Tipo tipo;

    @Column(name = "registrado_em", nullable = false)
    private Instant registradoEm;

    @Column(name = "registrado_por", nullable = false)
    private String registradoPor;

    @Column(name = "removido_em")
    private Instant removidoEm;

    @Column(name = "removido_por")
    private String removidoPor;

    protected Feriado() {}

    public Feriado(
            Long estabelecimentoId,
            LocalDate data,
            String nome,
            Tipo tipo,
            Instant registradoEm,
            String registradoPor) {
        this.estabelecimentoId = estabelecimentoId;
        this.data = data;
        this.nome = nome;
        this.tipo = tipo;
        this.registradoEm = registradoEm;
        this.registradoPor = registradoPor;
    }

    public Long getId() {
        return id;
    }

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public LocalDate getData() {
        return data;
    }

    public String getNome() {
        return nome;
    }

    public Tipo getTipo() {
        return tipo;
    }

    public boolean isRemovido() {
        return removidoEm != null;
    }

    /** Sai do calendário, mas fica no banco com quem e quando removeu. */
    public void remover(Instant quando, String quem) {
        this.removidoEm = quando;
        this.removidoPor = quem;
    }
}
