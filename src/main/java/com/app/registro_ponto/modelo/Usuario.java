package com.app.registro_ponto.modelo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

@Entity
@Table(name = "usuarios")
public class Usuario implements UserDetails {

    public enum Perfil {
        ADMIN,
        RH,
        FUNCIONARIO,
        /**
         * Somente leitura: consulta marcações e localização de qualquer funcionário, com rastro.
         */
        AUDITOR;

        public String getLabel() {
            return switch (this) {
                case ADMIN -> "Administrador";
                case RH -> "RH / Gestão";
                case FUNCIONARIO -> "Funcionário";
                case AUDITOR -> "Auditor";
            };
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String login;

    @Column(nullable = false)
    @JsonIgnore
    private String senha;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Perfil perfil;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "funcionario_id")
    private Funcionario funcionario;

    @Column(nullable = false)
    private boolean ativo = true;

    /** Verdadeiro até o próprio usuário trocar a senha que outra pessoa definiu. */
    @Column(name = "senha_provisoria", nullable = false)
    private boolean senhaProvisoria = true;

    /** Tokens emitidos antes deste instante deixam de valer. */
    @Column(name = "senha_alterada_em")
    private Instant senhaAlteradaEm;

    /** A sessão que vale agora (claim "sid" do token). Vazio: nenhuma sessão ativa. */
    @Column(name = "sessao_atual")
    private UUID sessaoAtual;

    public Usuario() {}

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + perfil.name()));
    }

    @Override
    public String getPassword() {
        return senha;
    }

    @Override
    public String getUsername() {
        return login;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return ativo;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return ativo;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getSenha() {
        return senha;
    }

    public void setSenha(String senha) {
        this.senha = senha;
    }

    public Perfil getPerfil() {
        return perfil;
    }

    public void setPerfil(Perfil perfil) {
        this.perfil = perfil;
    }

    public Funcionario getFuncionario() {
        return funcionario;
    }

    public void setFuncionario(Funcionario funcionario) {
        this.funcionario = funcionario;
    }

    public boolean isSenhaProvisoria() {
        return senhaProvisoria;
    }

    public void setSenhaProvisoria(boolean senhaProvisoria) {
        this.senhaProvisoria = senhaProvisoria;
    }

    public UUID getSessaoAtual() {
        return sessaoAtual;
    }

    public void setSessaoAtual(UUID sessaoAtual) {
        this.sessaoAtual = sessaoAtual;
    }

    public Instant getSenhaAlteradaEm() {
        return senhaAlteradaEm;
    }

    public void setSenhaAlteradaEm(Instant senhaAlteradaEm) {
        this.senhaAlteradaEm = senhaAlteradaEm;
    }

    /** Grava o hash da senha e marca quando mudou, o que derruba os tokens anteriores. */
    public void definirSenha(String hash, boolean provisoria, Instant quando) {
        this.senha = hash;
        this.senhaProvisoria = provisoria;
        this.senhaAlteradaEm = quando;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }
}
