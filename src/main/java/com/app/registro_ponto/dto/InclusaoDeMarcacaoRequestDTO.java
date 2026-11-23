package com.app.registro_ponto.dto;

import java.util.List;

/**
 * Pedido de inclusão do que o funcionário esqueceu de marcar: uma ou mais marcações (o intervalo
 * inteiro, por exemplo) com <b>uma só justificativa</b>, validadas em conjunto e gravadas de uma
 * vez. {@code dataHora} é local, em ISO (2026-11-22T08:00), no fuso da aplicação.
 */
public record InclusaoDeMarcacaoRequestDTO(List<NovaMarcacao> marcacoes, String justificativa) {

    public record NovaMarcacao(String tipoMarcacao, String dataHora) {}
}
