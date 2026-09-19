package com.app.registro_ponto.dto;

import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.Funcionario;

public class FuncionarioResumoDTO {
    private Long id;
    private String matricula;
    private String nome;
    private String turno;
    private Integer cargaHorariaSemanal;
    private boolean ativo;
    private Cargo cargo;
    private String perfil;
    private String perfilLabel;

    public static FuncionarioResumoDTO from(Funcionario f, String perfil, String perfilLabel) {
        FuncionarioResumoDTO dto = new FuncionarioResumoDTO();
        dto.setId(f.getId());
        dto.setMatricula(f.getMatricula());
        dto.setNome(f.getNome());
        dto.setTurno(f.getTurno());
        dto.setCargaHorariaSemanal(f.getCargaHorariaSemanal());
        dto.setAtivo(f.isAtivo());
        dto.setCargo(f.getCargo());
        dto.setPerfil(perfil);
        dto.setPerfilLabel(perfilLabel);
        return dto;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getMatricula() { return matricula; }
    public void setMatricula(String matricula) { this.matricula = matricula; }

    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }

    public String getTurno() { return turno; }
    public void setTurno(String turno) { this.turno = turno; }

    public Integer getCargaHorariaSemanal() { return cargaHorariaSemanal; }
    public void setCargaHorariaSemanal(Integer cargaHorariaSemanal) { this.cargaHorariaSemanal = cargaHorariaSemanal; }

    public boolean isAtivo() { return ativo; }
    public void setAtivo(boolean ativo) { this.ativo = ativo; }

    public Cargo getCargo() { return cargo; }
    public void setCargo(Cargo cargo) { this.cargo = cargo; }

    public String getPerfil() { return perfil; }
    public void setPerfil(String perfil) { this.perfil = perfil; }

    public String getPerfilLabel() { return perfilLabel; }
    public void setPerfilLabel(String perfilLabel) { this.perfilLabel = perfilLabel; }
}
