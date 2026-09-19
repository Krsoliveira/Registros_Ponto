package com.app.registro_ponto.dto;

import java.util.List;

public class AtualizarPermissaoDTO {
    private List<String> perfis;

    public List<String> getPerfis() { return perfis; }
    public void setPerfis(List<String> perfis) { this.perfis = perfis; }
}
