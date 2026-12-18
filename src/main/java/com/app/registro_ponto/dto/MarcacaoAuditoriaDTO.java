package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.RegistroPonto;
import java.time.ZoneOffset;

/**
 * Marcação como o auditor a consulta: com a coordenada, o NSR e o hash para conferência. Só sai por
 * uma consulta que deixa rastro na trilha.
 */
public record MarcacaoAuditoriaDTO(
        Long id,
        Long nsr,
        String tipoMarcacao,
        String tipoLabel,
        String instanteMarcacao,
        String instanteGravacao,
        String nomeLocal,
        Double latitude,
        Double longitude,
        String origem,
        String hash,
        boolean desconsiderada,
        String motivoDaDesconsideracao) {

    private static final int SEGUNDOS_POR_MINUTO = 60;

    public static MarcacaoAuditoriaDTO de(RegistroPonto r, String motivoDaDesconsideracao) {
        ZoneOffset deslocamento =
                r.getFusoMinutos() == null
                        ? ZoneOffset.UTC
                        : ZoneOffset.ofTotalSeconds(r.getFusoMinutos() * SEGUNDOS_POR_MINUTO);
        return new MarcacaoAuditoriaDTO(
                r.getId(),
                r.getNsr(),
                r.getTipoMarcacao().name(),
                r.getTipoMarcacao().getLabel(),
                r.getInstanteMarcacao() == null
                        ? null
                        : r.getInstanteMarcacao().atOffset(deslocamento).toString(),
                r.getInstanteGravacao() == null
                        ? null
                        : r.getInstanteGravacao().atOffset(deslocamento).toString(),
                r.getNomeLocal(),
                r.getLatitude(),
                r.getLongitude(),
                r.getOrigem() == null ? null : r.getOrigem().name(),
                r.getHash(),
                motivoDaDesconsideracao != null,
                motivoDaDesconsideracao);
    }
}
