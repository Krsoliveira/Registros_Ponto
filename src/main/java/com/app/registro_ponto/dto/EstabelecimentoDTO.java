package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Estabelecimento;

/** Entrada e saída do estabelecimento. {@code documento} é CNPJ ou CPF do empregador. */
public class EstabelecimentoDTO {

    private Long id;
    private String nome;
    private String documento;
    private String endereco;
    private Boolean ativo;

    public static EstabelecimentoDTO de(Estabelecimento e) {
        EstabelecimentoDTO dto = new EstabelecimentoDTO();
        dto.setId(e.getId());
        dto.setNome(e.getNome());
        dto.setDocumento(e.getDocumento());
        dto.setEndereco(e.getEndereco());
        dto.setAtivo(e.isAtivo());
        return dto;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getDocumento() {
        return documento;
    }

    public void setDocumento(String documento) {
        this.documento = documento;
    }

    public String getEndereco() {
        return endereco;
    }

    public void setEndereco(String endereco) {
        this.endereco = endereco;
    }

    public Boolean getAtivo() {
        return ativo;
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = ativo;
    }
}
