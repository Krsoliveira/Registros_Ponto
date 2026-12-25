package com.app.registro_ponto.dto;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.Cpf;
import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.Funcionario;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;

public class FuncionarioResumoDTO {
    private Long id;
    private String matricula;
    private String nome;
    private String turno;

    /** A carga que vale hoje (#147). */
    private BigDecimal cargaHorariaSemanal;

    /** A próxima carga já agendada e a data em que passa a valer; ausentes se não houver. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private BigDecimal proximaCargaHorariaSemanal;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private LocalDate proximaCargaVigenteDesde;

    /** O padrão em ciclo que vale hoje; ausente se a jornada é só a carga semanal. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private PadraoDeJornadaDTO padraoDeJornada;

    /** O padrão da próxima vigência; ausente se ela não tiver padrão. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private PadraoDeJornadaDTO proximoPadraoDeJornada;

    private LocalDate primeiroDiaDeTrabalho;

    private boolean ativo;
    private Cargo cargo;
    private String perfil;
    private String perfilLabel;

    /** CPF sempre mascarado na resposta (3 primeiros e 2 últimos dígitos). */
    private String cpfMascarado;

    private Long estabelecimentoId;

    /** Só aparece na resposta do cadastro, uma única vez, e só se foi gerada pelo sistema. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String senhaProvisoria;

    public static FuncionarioResumoDTO from(Funcionario f, String perfil, String perfilLabel) {
        FuncionarioResumoDTO dto = new FuncionarioResumoDTO();
        dto.setId(f.getId());
        dto.setMatricula(f.getMatricula());
        dto.setNome(f.getNome());
        dto.setTurno(f.getTurno());
        dto.setCargaHorariaSemanal(f.getCargaHorariaSemanal());
        dto.setAtivo(f.isAtivo());
        dto.setCargo(f.getCargo());
        dto.setPerfil(perfil);
        dto.setPerfilLabel(perfilLabel);
        dto.setCpfMascarado(Cpf.mascarar(f.getCpf()));
        dto.setEstabelecimentoId(
                f.getEstabelecimento() != null ? f.getEstabelecimento().getId() : null);
        dto.setPrimeiroDiaDeTrabalho(f.getPrimeiroDiaDeTrabalho());
        return dto;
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

    public BigDecimal getProximaCargaHorariaSemanal() {
        return proximaCargaHorariaSemanal;
    }

    public void setProximaCargaHorariaSemanal(BigDecimal proximaCargaHorariaSemanal) {
        this.proximaCargaHorariaSemanal = CalculoDaJornada.paraResposta(proximaCargaHorariaSemanal);
    }

    public LocalDate getProximaCargaVigenteDesde() {
        return proximaCargaVigenteDesde;
    }

    public void setProximaCargaVigenteDesde(LocalDate proximaCargaVigenteDesde) {
        this.proximaCargaVigenteDesde = proximaCargaVigenteDesde;
    }

    public BigDecimal getCargaHorariaSemanal() {
        return cargaHorariaSemanal;
    }

    public void setCargaHorariaSemanal(BigDecimal cargaHorariaSemanal) {
        this.cargaHorariaSemanal = CalculoDaJornada.paraResposta(cargaHorariaSemanal);
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }

    public Cargo getCargo() {
        return cargo;
    }

    public void setCargo(Cargo cargo) {
        this.cargo = cargo;
    }

    public String getPerfil() {
        return perfil;
    }

    public void setPerfil(String perfil) {
        this.perfil = perfil;
    }

    public String getPerfilLabel() {
        return perfilLabel;
    }

    public void setPerfilLabel(String perfilLabel) {
        this.perfilLabel = perfilLabel;
    }

    public String getCpfMascarado() {
        return cpfMascarado;
    }

    public void setCpfMascarado(String cpfMascarado) {
        this.cpfMascarado = cpfMascarado;
    }

    public String getSenhaProvisoria() {
        return senhaProvisoria;
    }

    public void setSenhaProvisoria(String senhaProvisoria) {
        this.senhaProvisoria = senhaProvisoria;
    }

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public void setEstabelecimentoId(Long estabelecimentoId) {
        this.estabelecimentoId = estabelecimentoId;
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

    public PadraoDeJornadaDTO getProximoPadraoDeJornada() {
        return proximoPadraoDeJornada;
    }

    public void setProximoPadraoDeJornada(PadraoDeJornadaDTO proximoPadraoDeJornada) {
        this.proximoPadraoDeJornada = proximoPadraoDeJornada;
    }
}
