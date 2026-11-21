package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Estabelecimento;

/** Só o necessário para escolher um estabelecimento em uma lista; não expõe documento nem NSR. */
public record EstabelecimentoOpcaoDTO(Long id, String nome) {

    public static EstabelecimentoOpcaoDTO de(Estabelecimento e) {
        return new EstabelecimentoOpcaoDTO(e.getId(), e.getNome());
    }
}
