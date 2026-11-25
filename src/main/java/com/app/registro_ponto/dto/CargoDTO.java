package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Cargo;

/**
 * Um cargo como a API o mostra. {@code titulo} continua existindo (o contrato só cresce) e é sempre
 * o nome do tipo; {@code funcionarios} diz quantos estão vinculados, para a tela saber se dá para
 * excluir.
 */
public record CargoDTO(
        Long id, String titulo, String grupo, String grupoNome, boolean ativo, long funcionarios) {

    public static CargoDTO de(Cargo cargo, long funcionarios) {
        return new CargoDTO(
                cargo.getId(),
                cargo.getTitulo(),
                cargo.getGrupo().name(),
                cargo.getGrupoNome(),
                cargo.isAtivo(),
                funcionarios);
    }
}
