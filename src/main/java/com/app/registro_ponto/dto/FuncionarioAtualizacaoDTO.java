package com.app.registro_ponto.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public class FuncionarioAtualizacaoDTO {
    private String nome;
    private String turno;
    private BigDecimal cargaHorariaSemanal;

    /**
     * A partir de quando vale a nova carga (hoje ou data futura; vazio = hoje). O passado não é
     * recalculado (#147).
     */
    private LocalDate cargaVigenteDesde;

    /** Nova jornada em ciclo, vigente a partir de {@code cargaVigenteDesde}. */
    private PadraoDeJornadaDTO padraoDeJornada;

    /** true = volta à regra da carga semanal, informada no mesmo pedido. */
    private Boolean removerPadraoDeJornada;

    private Long cargoId;

    /** CPF com ou sem máscara. Quem já tem CPF só pode trocá-lo se for ADMIN. */
    private String cpf;

    private Long estabelecimentoId;

    /** true = limpa o cargo (sem cargo) */
    private Boolean removerCargo;

    private Boolean ativo;

    /** Se informado, redefine a senha do usuário vinculado */
    private String novaSenha;

    /** ADMIN | RH | FUNCIONARIO */
    private String perfil;

    /** Primeiro dia de trabalho; não pode ser futuro. */
    private LocalDate primeiroDiaDeTrabalho;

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

    public LocalDate getCargaVigenteDesde() {
        return cargaVigenteDesde;
    }

    public void setCargaVigenteDesde(LocalDate cargaVigenteDesde) {
        this.cargaVigenteDesde = cargaVigenteDesde;
    }

    public Long getCargoId() {
        return cargoId;
    }

    public void setCargoId(Long cargoId) {
        this.cargoId = cargoId;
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

    public Boolean getRemoverCargo() {
        return removerCargo;
    }

    public void setRemoverCargo(Boolean removerCargo) {
        this.removerCargo = removerCargo;
    }

    public Boolean getAtivo() {
        return ativo;
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = ativo;
    }

    public String getNovaSenha() {
        return novaSenha;
    }

    public void setNovaSenha(String novaSenha) {
        this.novaSenha = novaSenha;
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

    public Boolean getRemoverPadraoDeJornada() {
        return removerPadraoDeJornada;
    }

    public void setRemoverPadraoDeJornada(Boolean removerPadraoDeJornada) {
        this.removerPadraoDeJornada = removerPadraoDeJornada;
    }
}
