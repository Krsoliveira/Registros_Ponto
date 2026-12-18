package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.TratamentoMarcacao;
import java.time.ZoneOffset;

/**
 * Uma inclusão como o auditor a vê: o que foi incluído, a justificativa e quando e por quem. Não
 * tem coordenada (a inclusão não guarda localização), então consultar não gera o evento de consulta
 * de localização.
 */
public record InclusaoAuditoriaDTO(
        Long id,
        String hora,
        String tipoMarcacao,
        String tipoLabel,
        String justificativa,
        String incluidaEm,
        String incluidaPor,
        boolean desconsiderada,
        String motivoDaDesconsideracao) {

    public static InclusaoAuditoriaDTO de(TratamentoMarcacao t, String motivoDaDesconsideracao) {
        ZoneOffset deslocamento = ZoneOffset.ofTotalSeconds(t.getFusoMinutos() * 60);
        return new InclusaoAuditoriaDTO(
                t.getId(),
                t.getHoraMarcacao().toString(),
                t.getTipoMarcacao().name(),
                t.getTipoMarcacao().getLabel(),
                t.getJustificativa(),
                t.getInstanteRegistro().atOffset(deslocamento).toString(),
                t.getAtorLogin(),
                motivoDaDesconsideracao != null,
                motivoDaDesconsideracao);
    }
}
