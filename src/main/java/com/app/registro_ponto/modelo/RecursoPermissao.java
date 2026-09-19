package com.app.registro_ponto.modelo;

/**
 * Recursos protegidos por perfil (quem pode fazer o quê).
 * Analogia: crachá de acesso a cada sala do sistema.
 */
public enum RecursoPermissao {
    FUNCIONARIO_CRUD("Cadastro de funcionários (CRUD)");

    private final String label;

    RecursoPermissao(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
