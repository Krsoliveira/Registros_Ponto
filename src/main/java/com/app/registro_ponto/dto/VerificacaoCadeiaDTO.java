package com.app.registro_ponto.dto;

/** Resultado da verificação da cadeia de marcações de um estabelecimento. */
public class VerificacaoCadeiaDTO {

    private boolean valida;
    private long marcacoesVerificadas;

    /** NSR da primeira divergência; nulo quando a cadeia é válida. */
    private Long nsrDaDivergencia;

    private String motivo;

    public static VerificacaoCadeiaDTO valida(long marcacoesVerificadas) {
        VerificacaoCadeiaDTO dto = new VerificacaoCadeiaDTO();
        dto.valida = true;
        dto.marcacoesVerificadas = marcacoesVerificadas;
        return dto;
    }

    public static VerificacaoCadeiaDTO invalida(
            long marcacoesVerificadas, long nsrDaDivergencia, String motivo) {
        VerificacaoCadeiaDTO dto = new VerificacaoCadeiaDTO();
        dto.valida = false;
        dto.marcacoesVerificadas = marcacoesVerificadas;
        dto.nsrDaDivergencia = nsrDaDivergencia;
        dto.motivo = motivo;
        return dto;
    }

    public boolean isValida() {
        return valida;
    }

    public long getMarcacoesVerificadas() {
        return marcacoesVerificadas;
    }

    public Long getNsrDaDivergencia() {
        return nsrDaDivergencia;
    }

    public String getMotivo() {
        return motivo;
    }
}
