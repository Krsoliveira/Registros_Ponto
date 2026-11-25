package com.app.registro_ponto.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

@Entity
@Table(
        name = "cargos",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_cargo_grupo",
                        columnNames = {"grupo"}))
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Cargo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String titulo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private GrupoCargo grupo;

    @Column(nullable = false)
    private boolean ativo = true;

    public Cargo() {}

    public Cargo(String titulo, GrupoCargo grupo) {
        this.titulo = titulo;
        this.grupo = grupo;
    }

    /** O cargo é só o tipo: o título é o nome do tipo (regra também imposta pelo banco). */
    public static Cargo doTipo(GrupoCargo grupo) {
        return new Cargo(grupo.getTitulo(), grupo);
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitulo() {
        return titulo;
    }

    public void setTitulo(String titulo) {
        this.titulo = titulo;
    }

    public GrupoCargo getGrupo() {
        return grupo;
    }

    /** Trocar o tipo troca também o título, que é sempre o nome do tipo. */
    public void setGrupo(GrupoCargo grupo) {
        this.grupo = grupo;
        this.titulo = grupo.getTitulo();
    }

    @JsonProperty("grupoNome")
    public String getGrupoNome() {
        return grupo != null ? grupo.getTitulo() : null;
    }
}
