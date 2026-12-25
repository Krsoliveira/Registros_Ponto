package com.app.registro_ponto.dto;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import java.math.BigDecimal;
import java.util.List;

public class ResumoDTO {
    private String nomeFuncionario;
    private String turno;
    private BigDecimal cargaHorariaSemanal;
    private double totalHoras;
    private double horasExtras;
    private double saldoBancoHoras;
    private List<RegistroPontoDTO> registros;

    /** Marcações do período que ficaram sem par; o total de horas não as conta. */
    private List<PendenciaDeMarcacaoDTO> pendencias = List.of();

    /** Feriados e pontos facultativos do período, com o trabalho feito neles (#148). */
    private List<FeriadoNoPeriodoDTO> feriados = List.of();

    public ResumoDTO() {}

    public ResumoDTO(
            String nomeFuncionario,
            String turno,
            BigDecimal cargaHorariaSemanal,
            double totalHoras,
            double horasExtras,
            double saldoBancoHoras,
            List<RegistroPontoDTO> registros) {
        this.nomeFuncionario = nomeFuncionario;
        this.turno = turno;
        this.cargaHorariaSemanal = CalculoDaJornada.paraResposta(cargaHorariaSemanal);
        this.totalHoras = totalHoras;
        this.horasExtras = horasExtras;
        this.saldoBancoHoras = saldoBancoHoras;
        this.registros = registros;
    }

    public String getNomeFuncionario() {
        return nomeFuncionario;
    }

    public void setNomeFuncionario(String v) {
        this.nomeFuncionario = v;
    }

    public String getTurno() {
        return turno;
    }

    public void setTurno(String v) {
        this.turno = v;
    }

    public BigDecimal getCargaHorariaSemanal() {
        return cargaHorariaSemanal;
    }

    public void setCargaHorariaSemanal(BigDecimal v) {
        this.cargaHorariaSemanal = CalculoDaJornada.paraResposta(v);
    }

    public double getTotalHoras() {
        return totalHoras;
    }

    public void setTotalHoras(double v) {
        this.totalHoras = v;
    }

    public double getHorasExtras() {
        return horasExtras;
    }

    public void setHorasExtras(double v) {
        this.horasExtras = v;
    }

    public double getSaldoBancoHoras() {
        return saldoBancoHoras;
    }

    public void setSaldoBancoHoras(double v) {
        this.saldoBancoHoras = v;
    }

    public List<RegistroPontoDTO> getRegistros() {
        return registros;
    }

    public void setRegistros(List<RegistroPontoDTO> v) {
        this.registros = v;
    }

    public List<FeriadoNoPeriodoDTO> getFeriados() {
        return feriados;
    }

    public void setFeriados(List<FeriadoNoPeriodoDTO> v) {
        this.feriados = v;
    }

    public List<PendenciaDeMarcacaoDTO> getPendencias() {
        return pendencias;
    }

    public void setPendencias(List<PendenciaDeMarcacaoDTO> v) {
        this.pendencias = v;
    }
}
