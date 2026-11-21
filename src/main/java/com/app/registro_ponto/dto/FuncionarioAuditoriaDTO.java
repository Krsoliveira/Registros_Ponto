package com.app.registro_ponto.dto;

import com.app.registro_ponto.dominio.Cpf;
import com.app.registro_ponto.modelo.Funcionario;

/** O que o auditor vê na lista de funcionários: identificação, com o CPF sempre mascarado. */
public record FuncionarioAuditoriaDTO(
        Long id,
        String matricula,
        String nome,
        String cpfMascarado,
        Long estabelecimentoId,
        boolean ativo) {

    public static FuncionarioAuditoriaDTO de(Funcionario f) {
        return new FuncionarioAuditoriaDTO(
                f.getId(),
                f.getMatricula(),
                f.getNome(),
                Cpf.mascarar(f.getCpf()),
                f.getEstabelecimento() == null ? null : f.getEstabelecimento().getId(),
                f.isAtivo());
    }
}
