package com.app.registro_ponto.dto;

import java.util.List;

/** Pedido para vincular vários funcionários ao mesmo estabelecimento de uma vez. */
public class VinculoEmLoteDTO {

    private Long estabelecimentoId;
    private List<Long> funcionarioIds;

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public void setEstabelecimentoId(Long estabelecimentoId) {
        this.estabelecimentoId = estabelecimentoId;
    }

    public List<Long> getFuncionarioIds() {
        return funcionarioIds;
    }

    public void setFuncionarioIds(List<Long> funcionarioIds) {
        this.funcionarioIds = funcionarioIds;
    }
}
