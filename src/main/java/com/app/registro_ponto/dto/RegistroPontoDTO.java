package com.app.registro_ponto.dto;

public class RegistroPontoDTO {
    private Long id;
    private String data;
    private String hora;
    private String tipoMarcacao;
    private String tipoLabel;
    private String nomeLocal;
    private Double latitude;
    private Double longitude;

    /** NSR do estabelecimento; nulo nas marcações anteriores à T4. */
    private Long nsr;

    /**
     * Instantes com o fuso da marcação (ISO-8601 com deslocamento, ex.:
     * 2026-11-21T09:30:15.123456-03:00).
     */
    private String instanteMarcacao;

    private String instanteGravacao;

    /**
     * Verdadeiro quando a coordenada existe mas quem consulta não pode vê-la (só o próprio
     * funcionário e o auditor veem). Não diz se havia coordenada.
     */
    private boolean localizacaoRestrita;

    /**
     * Verdadeiro para o que o funcionário incluiu depois (marcação esquecida): a marcação original
     * nunca vira "incluída". Quem lê o histórico sempre distingue uma da outra.
     */
    private boolean incluida;

    /** A justificativa da inclusão; nula nas marcações originais. */
    private String justificativa;

    /** Verdadeiro quando o RH desconsiderou a marcação: ela segue gravada, mas não conta. */
    private boolean desconsiderada;

    /** Por que o RH desconsiderou; nulo se a marcação não foi desconsiderada. */
    private String motivoDaDesconsideracao;

    /** Verdadeiro quando a marcação é depois das 23:30 (hora local): aceita, mas sinalizada. */
    private boolean aposLimiteDoDia;

    public RegistroPontoDTO() {}

    public RegistroPontoDTO(
            Long id,
            String data,
            String hora,
            String tipoMarcacao,
            String tipoLabel,
            String nomeLocal,
            Double latitude,
            Double longitude) {
        this.id = id;
        this.data = data;
        this.hora = hora;
        this.tipoMarcacao = tipoMarcacao;
        this.tipoLabel = tipoLabel;
        this.nomeLocal = nomeLocal;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public boolean isDesconsiderada() {
        return desconsiderada;
    }

    public String getMotivoDaDesconsideracao() {
        return motivoDaDesconsideracao;
    }

    /** Marca como desconsiderada, com o motivo; sem efeito se o motivo vier nulo. */
    public RegistroPontoDTO desconsiderada(String motivo) {
        if (motivo != null) {
            this.desconsiderada = true;
            this.motivoDaDesconsideracao = motivo;
        }
        return this;
    }

    public boolean isLocalizacaoRestrita() {
        return localizacaoRestrita;
    }

    public void setLocalizacaoRestrita(boolean localizacaoRestrita) {
        this.localizacaoRestrita = localizacaoRestrita;
    }

    public Long getNsr() {
        return nsr;
    }

    public void setNsr(Long nsr) {
        this.nsr = nsr;
    }

    public String getInstanteMarcacao() {
        return instanteMarcacao;
    }

    public void setInstanteMarcacao(String instanteMarcacao) {
        this.instanteMarcacao = instanteMarcacao;
    }

    public String getInstanteGravacao() {
        return instanteGravacao;
    }

    public void setInstanteGravacao(String instanteGravacao) {
        this.instanteGravacao = instanteGravacao;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public String getHora() {
        return hora;
    }

    public void setHora(String hora) {
        this.hora = hora;
    }

    public String getTipoMarcacao() {
        return tipoMarcacao;
    }

    public void setTipoMarcacao(String tipoMarcacao) {
        this.tipoMarcacao = tipoMarcacao;
    }

    public String getTipoLabel() {
        return tipoLabel;
    }

    public void setTipoLabel(String tipoLabel) {
        this.tipoLabel = tipoLabel;
    }

    public String getNomeLocal() {
        return nomeLocal;
    }

    public void setNomeLocal(String nomeLocal) {
        this.nomeLocal = nomeLocal;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public boolean isAposLimiteDoDia() {
        return aposLimiteDoDia;
    }

    public void setAposLimiteDoDia(boolean aposLimiteDoDia) {
        this.aposLimiteDoDia = aposLimiteDoDia;
    }

    public boolean isIncluida() {
        return incluida;
    }

    public void setIncluida(boolean incluida) {
        this.incluida = incluida;
    }

    public String getJustificativa() {
        return justificativa;
    }

    public void setJustificativa(String justificativa) {
        this.justificativa = justificativa;
    }
}
