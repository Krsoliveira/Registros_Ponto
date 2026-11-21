package com.app.registro_ponto.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Empregador/local de trabalho. O documento é CNPJ (numérico ou alfanumérico) ou CPF, sem
 * pontuação.
 */
@Entity
@Table(name = "estabelecimentos")
public class Estabelecimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String nome;

    @Column(nullable = false, unique = true, length = 14)
    private String documento;

    @Column private String endereco;

    @Column(nullable = false)
    private boolean ativo = true;

    /**
     * Zona do estabelecimento (ZoneId). Nesta versão precisa ser a zona de negócio da aplicação.
     */
    @Column(nullable = false, length = 40)
    private String fuso;

    /** Último NSR entregue. Avança na mesma transação da marcação, com a linha bloqueada. */
    @Column(name = "nsr_atual", nullable = false)
    private long nsrAtual;

    /** Hash da última marcação, usado como hash anterior da próxima. */
    @Column(name = "ultimo_hash", nullable = false, length = 64)
    private String ultimoHash = "0".repeat(64);

    public Estabelecimento() {}

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getDocumento() {
        return documento;
    }

    public void setDocumento(String documento) {
        this.documento = documento;
    }

    public String getEndereco() {
        return endereco;
    }

    public void setEndereco(String endereco) {
        this.endereco = endereco;
    }

    public String getFuso() {
        return fuso;
    }

    public void setFuso(String fuso) {
        this.fuso = fuso;
    }

    public long getNsrAtual() {
        return nsrAtual;
    }

    public String getUltimoHash() {
        return ultimoHash;
    }

    /** Registra a marcação que acabou de ser gravada como a última da cadeia. */
    public void avancarCadeia(long nsr, String hash) {
        this.nsrAtual = nsr;
        this.ultimoHash = hash;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }
}
