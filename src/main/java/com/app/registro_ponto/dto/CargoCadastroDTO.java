package com.app.registro_ponto.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Cadastro e troca de tipo de um cargo. O {@code titulo} ainda é aceito para não quebrar quem já o
 * envia, mas é ignorado: o cargo é só o tipo ({@code grupo}).
 */
public class CargoCadastroDTO {

    private String titulo;

    @NotBlank private String grupo;

    public String getTitulo() {
        return titulo;
    }

    public void setTitulo(String titulo) {
        this.titulo = titulo;
    }

    public String getGrupo() {
        return grupo;
    }

    public void setGrupo(String grupo) {
        this.grupo = grupo;
    }
}
