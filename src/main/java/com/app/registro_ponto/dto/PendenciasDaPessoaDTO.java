package com.app.registro_ponto.dto;

import java.util.List;

/** Uma pessoa da equipe com as marcações incompletas dos últimos dias (visão do RH e do admin). */
public record PendenciasDaPessoaDTO(
        String matricula, String nome, List<PendenciaDeMarcacaoDTO> pendencias) {}
