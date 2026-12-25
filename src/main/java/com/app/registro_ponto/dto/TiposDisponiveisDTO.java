package com.app.registro_ponto.dto;

import java.time.LocalDate;
import java.util.List;

public class TiposDisponiveisDTO {

    private boolean dentroDoTrabalho;
    private boolean turnoEncerrado;
    private List<TipoDisponivel> tipos;

    /** false enquanto faltar CPF ou estabelecimento ativo: a marcação seria recusada. */
    private boolean cadastroCompleto = true;

    /** O que falta no cadastro, para mostrar antes de o funcionário tentar marcar. */
    private String pendenciaDoCadastro;

    /** A inclusão de marcação esquecida está ligada neste ambiente (chave de configuração). */
    private boolean inclusaoDeMarcacaoHabilitada;

    /** O tratamento de marcações pelo RH está ligado neste ambiente (a tela só aparece assim). */
    private boolean tratamentoDeMarcacaoHabilitado;

    /** Quantos dias para trás a inclusão aceita. */
    private int diasDaJanelaDeInclusao;

    /**
     * O estabelecimento do funcionário (ou null se ainda não tem): a tela lista as escalas dele.
     */
    private Long estabelecimentoId;

    private LocalDate feriasAte;

    public LocalDate getFeriasAte() {
        return feriasAte;
    }

    public void setFeriasAte(LocalDate feriasAte) {
        this.feriasAte = feriasAte;
    }

    public Long getEstabelecimentoId() {
        return estabelecimentoId;
    }

    public void setEstabelecimentoId(Long estabelecimentoId) {
        this.estabelecimentoId = estabelecimentoId;
    }

    public boolean isInclusaoDeMarcacaoHabilitada() {
        return inclusaoDeMarcacaoHabilitada;
    }

    public void setInclusaoDeMarcacaoHabilitada(boolean inclusaoDeMarcacaoHabilitada) {
        this.inclusaoDeMarcacaoHabilitada = inclusaoDeMarcacaoHabilitada;
    }

    public boolean isTratamentoDeMarcacaoHabilitado() {
        return tratamentoDeMarcacaoHabilitado;
    }

    public void setTratamentoDeMarcacaoHabilitado(boolean tratamentoDeMarcacaoHabilitado) {
        this.tratamentoDeMarcacaoHabilitado = tratamentoDeMarcacaoHabilitado;
    }

    public int getDiasDaJanelaDeInclusao() {
        return diasDaJanelaDeInclusao;
    }

    public void setDiasDaJanelaDeInclusao(int diasDaJanelaDeInclusao) {
        this.diasDaJanelaDeInclusao = diasDaJanelaDeInclusao;
    }

    public static class TipoDisponivel {
        private String tipo;
        private String label;
        private String cor;

        public TipoDisponivel() {}

        public TipoDisponivel(String tipo, String label, String cor) {
            this.tipo = tipo;
            this.label = label;
            this.cor = cor;
        }

        public String getTipo() {
            return tipo;
        }

        public void setTipo(String tipo) {
            this.tipo = tipo;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getCor() {
            return cor;
        }

        public void setCor(String cor) {
            this.cor = cor;
        }
    }

    public boolean isDentroDoTrabalho() {
        return dentroDoTrabalho;
    }

    public void setDentroDoTrabalho(boolean dentroDoTrabalho) {
        this.dentroDoTrabalho = dentroDoTrabalho;
    }

    public boolean isTurnoEncerrado() {
        return turnoEncerrado;
    }

    public void setTurnoEncerrado(boolean turnoEncerrado) {
        this.turnoEncerrado = turnoEncerrado;
    }

    public boolean isCadastroCompleto() {
        return cadastroCompleto;
    }

    public void setCadastroCompleto(boolean cadastroCompleto) {
        this.cadastroCompleto = cadastroCompleto;
    }

    public String getPendenciaDoCadastro() {
        return pendenciaDoCadastro;
    }

    public void setPendenciaDoCadastro(String pendenciaDoCadastro) {
        this.pendenciaDoCadastro = pendenciaDoCadastro;
    }

    public List<TipoDisponivel> getTipos() {
        return tipos;
    }

    public void setTipos(List<TipoDisponivel> tipos) {
        this.tipos = tipos;
    }
}
