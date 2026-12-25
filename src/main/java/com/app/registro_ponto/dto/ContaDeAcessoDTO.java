package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Usuario;

/** Uma conta de acesso sem funcionário. {@code propria} é a de quem consulta. */
public record ContaDeAcessoDTO(
        Long id, String login, String perfil, String perfilLabel, boolean ativo, boolean propria) {

    public static ContaDeAcessoDTO de(Usuario u, Usuario quem) {
        return new ContaDeAcessoDTO(
                u.getId(),
                u.getLogin(),
                u.getPerfil().name(),
                u.getPerfil().getLabel(),
                u.isAtivo(),
                u.getId().equals(quem.getId()));
    }
}
