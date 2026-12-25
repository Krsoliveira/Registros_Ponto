package com.app.registro_ponto.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class FuncionarioDTO {
    private String matricula;
    private String nome;
    private String turno;
    private BigDecimal cargaHorariaSemanal;

    /** Jornada em ciclo (opcional). Com ela, a carga semanal é a média do ciclo. */
    private PadraoDeJornadaDTO padraoDeJornada;

    private Long cargoId;
    private String senha;

    /** CPF do trabalhador, com ou sem máscara. Obrigatório no cadastro. */
    private String cpf;

    private Long estabelecimentoId;

    /** ADMIN | RH | FUNCIONARIO — opcional no cadastro (padrão FUNCIONARIO) */
    private String perfil;

    /** Dia em que o esperado de trabalho passa a contar; padrão = hoje. */
    private LocalDate primeiroDiaDeTrabalho;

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

    public Long getCargoId() {
        return cargoId;
    }

    public void setCargoId(Long cargoId) {
        this.cargoId = cargoId;
    }

    public String getSenha() {
        return senha;
    }

    public void setSenha(String senha) {
        this.senha = senha;
    }

    public String getCpf() {
        return cpf;
    }

    public void setCpf(String cpf) {
        this.cpf = cpf;
    }

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public void setEstabelecimentoId(Long estabelecimentoId) {
        this.estabelecimentoId = estabelecimentoId;
    }

    public String getPerfil() {
        return perfil;
    }

    public void setPerfil(String perfil) {
        this.perfil = perfil;
    }

    public LocalDate getPrimeiroDiaDeTrabalho() {
        return primeiroDiaDeTrabalho;
    }

    public void setPrimeiroDiaDeTrabalho(LocalDate primeiroDiaDeTrabalho) {
        this.primeiroDiaDeTrabalho = primeiroDiaDeTrabalho;
    }

    public PadraoDeJornadaDTO getPadraoDeJornada() {
        return padraoDeJornada;
    }

    public void setPadraoDeJornada(PadraoDeJornadaDTO padraoDeJornada) {
        this.padraoDeJornada = padraoDeJornada;
    }
}
