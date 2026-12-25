package com.app.registro_ponto.modelo;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "funcionarios")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
public class Funcionario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    @NotBlank
    private String matricula;

    @Column(nullable = false)
    @NotBlank
    private String nome;

    @Column(nullable = false)
    private String turno;

    @Column(name = "carga_horaria_semanal", nullable = false, precision = 5, scale = 2)
    @NotNull
    private BigDecimal cargaHorariaSemanal;

    @Column(nullable = false)
    private boolean ativo = true;

    /** Primeiro dia em que o esperado de trabalho passa a contar (# início de jornada). */
    @Column(name = "primeiro_dia_de_trabalho", nullable = false)
    private LocalDate primeiroDiaDeTrabalho;

    @CreationTimestamp
    @Column(name = "data_cadastro", updatable = false)
    private LocalDate dataCadastro;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cargo_id")
    private Cargo cargo;

    /** CPF só com os 11 dígitos; nulo nos funcionários anteriores à T3 até o RH preencher. */
    @Column(length = 11, unique = true)
    private String cpf;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "estabelecimento_id")
    private Estabelecimento estabelecimento;

    public Funcionario() {}

    public Funcionario(
            String matricula, String nome, String turno, BigDecimal cargaHorariaSemanal) {
        this.matricula = matricula;
        this.nome = nome;
        this.turno = turno != null ? turno : "Comercial";
        this.cargaHorariaSemanal =
                cargaHorariaSemanal != null ? cargaHorariaSemanal : BigDecimal.valueOf(44);
    }

    public Funcionario(String matricula, String nome, String turno, Integer cargaHorariaSemanal) {
        this(
                matricula,
                nome,
                turno,
                cargaHorariaSemanal == null ? null : BigDecimal.valueOf(cargaHorariaSemanal));
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getMatricula() {
        return matricula;
    }

    public void setMatricula(String matricula) {
        this.matricula = matricula;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getTurno() {
        return turno;
    }

    public void setTurno(String turno) {
        this.turno = turno;
    }

    public BigDecimal getCargaHorariaSemanal() {
        return cargaHorariaSemanal;
    }

    public void setCargaHorariaSemanal(BigDecimal cargaHorariaSemanal) {
        this.cargaHorariaSemanal = cargaHorariaSemanal;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }

    public LocalDate getPrimeiroDiaDeTrabalho() {
        return primeiroDiaDeTrabalho;
    }

    public void setPrimeiroDiaDeTrabalho(LocalDate primeiroDiaDeTrabalho) {
        this.primeiroDiaDeTrabalho = primeiroDiaDeTrabalho;
    }

    public LocalDate getDataCadastro() {
        return dataCadastro;
    }

    public void setDataCadastro(LocalDate dataCadastro) {
        this.dataCadastro = dataCadastro;
    }

    public Cargo getCargo() {
        return cargo;
    }

    public void setCargo(Cargo cargo) {
        this.cargo = cargo;
    }

    public String getCpf() {
        return cpf;
    }

    public void setCpf(String cpf) {
        this.cpf = cpf;
    }

    public Estabelecimento getEstabelecimento() {
        return estabelecimento;
    }

    public void setEstabelecimento(Estabelecimento estabelecimento) {
        this.estabelecimento = estabelecimento;
    }
}
