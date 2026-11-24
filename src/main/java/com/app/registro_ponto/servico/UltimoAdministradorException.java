package com.app.registro_ponto.servico;

/**
 * Desativar ou rebaixar o último administrador ativo deixaria o sistema sem quem o administre, e a
 * recuperação seria só por acesso direto ao banco (erro de negócio previsto, vira 409).
 */
public class UltimoAdministradorException extends RuntimeException {

    public UltimoAdministradorException() {
        super(
                "Não é possível desativar nem rebaixar o último administrador ativo."
                        + " Promova outro administrador antes.");
    }
}
