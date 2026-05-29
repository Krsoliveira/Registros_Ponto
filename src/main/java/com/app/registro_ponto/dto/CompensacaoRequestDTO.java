package com.app.registro_ponto.dto;

public class CompensacaoRequestDTO {
    private String motivo;
    private Double horasCompensadas;
    private String tipo;
    private String dataCompensacao;

    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }

    public Double getHorasCompensadas() { return horasCompensadas; }
    public void setHorasCompensadas(Double horasCompensadas) { this.horasCompensadas = horasCompensadas; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public String getDataCompensacao() { return dataCompensacao; }
    public void setDataCompensacao(String dataCompensacao) { this.dataCompensacao = dataCompensacao; }
}
