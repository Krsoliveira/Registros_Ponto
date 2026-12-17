package com.app.registro_ponto.modelo;

import java.util.Set;

/**
 * Recursos protegidos por perfil (quem pode fazer o quê). Analogia: crachá de acesso a cada sala do
 * sistema. Cada recurso diz quais perfis podem recebê-lo; a matriz de permissões escolhe entre
 * eles. O auditor é somente leitura e não recebe nenhum.
 */
public enum RecursoPermissao {
    FUNCIONARIO_CRUD(
            "Cadastro de funcionários (CRUD)",
            Set.of(Usuario.Perfil.ADMIN, Usuario.Perfil.RH),
            Set.of(Usuario.Perfil.ADMIN, Usuario.Perfil.RH, Usuario.Perfil.FUNCIONARIO)),
    /** Tratar marcação dos outros nunca vai para o perfil funcionário (ADR-0010). */
    TRATAR_MARCACAO(
            "Tratamento de marcações (desconsiderar e substituir)",
            Set.of(Usuario.Perfil.ADMIN, Usuario.Perfil.RH),
            Set.of(Usuario.Perfil.ADMIN, Usuario.Perfil.RH));

    private final String label;
    private final Set<Usuario.Perfil> perfisPorPadrao;
    private final Set<Usuario.Perfil> perfisAceitos;

    RecursoPermissao(
            String label, Set<Usuario.Perfil> perfisPorPadrao, Set<Usuario.Perfil> perfisAceitos) {
        this.label = label;
        this.perfisPorPadrao = perfisPorPadrao;
        this.perfisAceitos = perfisAceitos;
    }

    public String getLabel() {
        return label;
    }

    public boolean aceita(Usuario.Perfil perfil) {
        return perfisAceitos.contains(perfil);
    }

    public boolean nasceCom(Usuario.Perfil perfil) {
        return perfisPorPadrao.contains(perfil);
    }
}
