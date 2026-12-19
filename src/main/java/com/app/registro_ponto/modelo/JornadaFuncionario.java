package com.app.registro_ponto.modelo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Uma carga horária semanal de um funcionário, vigente a partir de uma data (#147). */
@Entity
@Table(name = "jornada_funcionario")
public class JornadaFuncionario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "funcionario_id", nullable = false)
    private Long funcionarioId;

    @Column(name = "carga_horaria_semanal", nullable = false, precision = 5, scale = 2)
    private BigDecimal cargaHorariaSemanal;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDesde;

    @Column(name = "registrado_em", nullable = false)
    private Instant registradoEm;

    @Column(name = "registrado_por", nullable = false)
    private String registradoPor;

    protected JornadaFuncionario() {}

    public JornadaFuncionario(
            Long funcionarioId,
            BigDecimal cargaHorariaSemanal,
            LocalDate vigenteDesde,
            Instant registradoEm,
            String registradoPor) {
        this.funcionarioId = funcionarioId;
        this.cargaHorariaSemanal = cargaHorariaSemanal;
        this.vigenteDesde = vigenteDesde;
        this.registradoEm = registradoEm;
        this.registradoPor = registradoPor;
    }

    public Long getId() {
        return id;
    }

    public Long getFuncionarioId() {
        return funcionarioId;
    }

    public BigDecimal getCargaHorariaSemanal() {
        return cargaHorariaSemanal;
    }

    public LocalDate getVigenteDesde() {
        return vigenteDesde;
    }

    /** Nova carga para a mesma data de vigência (a última alteração do dia vale). */
    public void corrigirCarga(BigDecimal carga, Instant quando, String quem) {
        this.cargaHorariaSemanal = carga;
        this.registradoEm = quando;
        this.registradoPor = quem;
    }
}
