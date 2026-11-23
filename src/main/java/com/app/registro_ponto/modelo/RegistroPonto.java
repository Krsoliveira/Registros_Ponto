package com.app.registro_ponto.modelo;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "registros_ponto")
public class RegistroPonto implements com.app.registro_ponto.dominio.Marcacao {

    /** Como o registro nasceu: gravado pelo sistema ou preenchido pela migração dos legados. */
    public enum Origem {
        NOVA,
        MIGRADA
    }

    public enum TipoMarcacao {
        ENTRADA,
        SAIDA_INTERVALO,
        RETORNO_INTERVALO,
        SAIDA_INTERMEDIARIA,
        RETORNO_INTERMEDIARIO,
        SAIDA_FINAL;

        public String getLabel() {
            return switch (this) {
                case ENTRADA -> "Entrada";
                case SAIDA_INTERVALO -> "Saída Intervalo";
                case RETORNO_INTERVALO -> "Retorno Intervalo";
                case SAIDA_INTERMEDIARIA -> "Saída Intermediária";
                case RETORNO_INTERMEDIARIO -> "Retorno Intermediário";
                case SAIDA_FINAL -> "Saída Final";
            };
        }

        public boolean isEntrada() {
            return this == ENTRADA || this == RETORNO_INTERVALO || this == RETORNO_INTERMEDIARIO;
        }

        public boolean isSaida() {
            return this == SAIDA_INTERVALO || this == SAIDA_INTERMEDIARIA || this == SAIDA_FINAL;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "funcionario_id", nullable = false)
    private Funcionario funcionario;

    @Column(name = "hora_marcacao", nullable = false)
    private LocalDateTime horaMarcacao;

    @Column(name = "tipo_marcacao", nullable = false)
    @Enumerated(EnumType.STRING)
    private TipoMarcacao tipoMarcacao;

    @Column(name = "nome_local")
    private String nomeLocal;

    @Column private Double latitude;

    @Column private Double longitude;

    /** Número sequencial por estabelecimento, sem lacunas. */
    @Column(nullable = false)
    private Long nsr;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "estabelecimento_id", nullable = false)
    private Estabelecimento estabelecimento;

    /** Cópia do CPF no momento da marcação: identifica o trabalhador historicamente. */
    @Column(length = 11)
    private String cpf;

    @Column(name = "instante_marcacao", nullable = false)
    private Instant instanteMarcacao;

    @Column(name = "instante_gravacao", nullable = false)
    private Instant instanteGravacao;

    @Column(name = "fuso_minutos", nullable = false)
    private Short fusoMinutos;

    @Column(length = 64, nullable = false)
    private String hash;

    @Column(name = "hash_anterior", length = 64, nullable = false)
    private String hashAnterior;

    @Column(name = "versao_hash", nullable = false)
    private Short versaoHash;

    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    private Origem origem;

    public RegistroPonto() {}

    public RegistroPonto(
            Funcionario funcionario,
            LocalDateTime horaMarcacao,
            TipoMarcacao tipoMarcacao,
            String nomeLocal,
            Double latitude,
            Double longitude) {
        this.funcionario = funcionario;
        this.horaMarcacao = horaMarcacao;
        this.tipoMarcacao = tipoMarcacao;
        this.nomeLocal = nomeLocal;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @Override
    public Long idDoFuncionario() {
        return funcionario.getId();
    }

    public Funcionario getFuncionario() {
        return funcionario;
    }

    public void setFuncionario(Funcionario funcionario) {
        this.funcionario = funcionario;
    }

    public LocalDateTime getHoraMarcacao() {
        return horaMarcacao;
    }

    public void setHoraMarcacao(LocalDateTime horaMarcacao) {
        this.horaMarcacao = horaMarcacao;
    }

    public TipoMarcacao getTipoMarcacao() {
        return tipoMarcacao;
    }

    public void setTipoMarcacao(TipoMarcacao tipoMarcacao) {
        this.tipoMarcacao = tipoMarcacao;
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

    public Long getNsr() {
        return nsr;
    }

    public void setNsr(Long nsr) {
        this.nsr = nsr;
    }

    public Estabelecimento getEstabelecimento() {
        return estabelecimento;
    }

    public void setEstabelecimento(Estabelecimento estabelecimento) {
        this.estabelecimento = estabelecimento;
    }

    public String getCpf() {
        return cpf;
    }

    public void setCpf(String cpf) {
        this.cpf = cpf;
    }

    public Instant getInstanteMarcacao() {
        return instanteMarcacao;
    }

    public void setInstanteMarcacao(Instant instanteMarcacao) {
        this.instanteMarcacao = instanteMarcacao;
    }

    public Instant getInstanteGravacao() {
        return instanteGravacao;
    }

    public void setInstanteGravacao(Instant instanteGravacao) {
        this.instanteGravacao = instanteGravacao;
    }

    public Short getFusoMinutos() {
        return fusoMinutos;
    }

    public void setFusoMinutos(Short fusoMinutos) {
        this.fusoMinutos = fusoMinutos;
    }

    public String getHash() {
        return hash;
    }

    public void setHash(String hash) {
        this.hash = hash;
    }

    public String getHashAnterior() {
        return hashAnterior;
    }

    public void setHashAnterior(String hashAnterior) {
        this.hashAnterior = hashAnterior;
    }

    public Short getVersaoHash() {
        return versaoHash;
    }

    public void setVersaoHash(Short versaoHash) {
        this.versaoHash = versaoHash;
    }

    public Origem getOrigem() {
        return origem;
    }

    public void setOrigem(Origem origem) {
        this.origem = origem;
    }
}
