package com.app.registro_ponto.modelo;

import jakarta.persistence.*;

@Entity
@Table(name = "permissoes_perfil",
       uniqueConstraints = @UniqueConstraint(columnNames = {"recurso", "perfil"}))
public class PermissaoPerfil {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 60)
    @Enumerated(EnumType.STRING)
    private RecursoPermissao recurso;

    @Column(nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private Usuario.Perfil perfil;

    @Column(nullable = false)
    private boolean permitido = true;

    public PermissaoPerfil() {}

    public PermissaoPerfil(RecursoPermissao recurso, Usuario.Perfil perfil, boolean permitido) {
        this.recurso = recurso;
        this.perfil = perfil;
        this.permitido = permitido;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public RecursoPermissao getRecurso() { return recurso; }
    public void setRecurso(RecursoPermissao recurso) { this.recurso = recurso; }

    public Usuario.Perfil getPerfil() { return perfil; }
    public void setPerfil(Usuario.Perfil perfil) { this.perfil = perfil; }

    public boolean isPermitido() { return permitido; }
    public void setPermitido(boolean permitido) { this.permitido = permitido; }
}
