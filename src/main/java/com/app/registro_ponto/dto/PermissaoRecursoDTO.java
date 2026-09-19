package com.app.registro_ponto.dto;

import java.util.List;

public class PermissaoRecursoDTO {
    private String recurso;
    private String recursoLabel;
    private List<String> perfisPermitidos;
    private List<PerfilOpcaoDTO> todosPerfis;

    public String getRecurso() { return recurso; }
    public void setRecurso(String recurso) { this.recurso = recurso; }

    public String getRecursoLabel() { return recursoLabel; }
    public void setRecursoLabel(String recursoLabel) { this.recursoLabel = recursoLabel; }

    public List<String> getPerfisPermitidos() { return perfisPermitidos; }
    public void setPerfisPermitidos(List<String> perfisPermitidos) { this.perfisPermitidos = perfisPermitidos; }

    public List<PerfilOpcaoDTO> getTodosPerfis() { return todosPerfis; }
    public void setTodosPerfis(List<PerfilOpcaoDTO> todosPerfis) { this.todosPerfis = todosPerfis; }

    public static class PerfilOpcaoDTO {
        private String codigo;
        private String label;

        public PerfilOpcaoDTO() {}
        public PerfilOpcaoDTO(String codigo, String label) {
            this.codigo = codigo;
            this.label = label;
        }

        public String getCodigo() { return codigo; }
        public void setCodigo(String codigo) { this.codigo = codigo; }
        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }
    }
}
