package com.app.registro_ponto.dto;

import jakarta.validation.constraints.NotBlank;

public class ResetSenhaDTO {

    @NotBlank(message = "Informe a nova senha.")
    private String novaSenha;

    public String getNovaSenha() { return novaSenha; }
    public void setNovaSenha(String novaSenha) { this.novaSenha = novaSenha; }
}
