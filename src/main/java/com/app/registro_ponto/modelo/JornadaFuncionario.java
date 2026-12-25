package com.app.registro_ponto.modelo;

import com.app.registro_ponto.dominio.PadraoDeJornada;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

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

    // As três colunas do padrão em ciclo vêm juntas ou nenhuma (CHECK da V22).
    @Column(name = "minutos_por_dia")
    private short[] minutosPorDia;

    @Column(name = "referencia_do_ciclo")
    private LocalDate referenciaDoCiclo;

    @Column(name = "feriado_abate")
    private Boolean feriadoAbate;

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

    /** O padrão em ciclo desta vigência, ou {@code null} se vale só a carga semanal. */
    public PadraoDeJornada getPadrao() {
        if (minutosPorDia == null) {
            return null;
        }
        List<Integer> minutos =
                IntStream.range(0, minutosPorDia.length)
                        .mapToObj(i -> (int) minutosPorDia[i])
                        .toList();
        return new PadraoDeJornada(minutos, referenciaDoCiclo, feriadoAbate);
    }

    /** Grava o padrão; {@code null} volta à regra da carga semanal. */
    public void definirPadrao(PadraoDeJornada padrao) {
        if (padrao == null) {
            minutosPorDia = null;
            referenciaDoCiclo = null;
            feriadoAbate = null;
            return;
        }
        short[] minutos = new short[padrao.minutosPorDia().size()];
        for (int i = 0; i < minutos.length; i++) {
            minutos[i] = padrao.minutosPorDia().get(i).shortValue();
        }
        minutosPorDia = minutos;
        referenciaDoCiclo = padrao.referencia();
        feriadoAbate = padrao.feriadoAbate();
    }

    /** Nova carga para a mesma data de vigência (a última alteração do dia vale). */
    public void corrigirCarga(BigDecimal carga, Instant quando, String quem) {
        this.cargaHorariaSemanal = carga;
        this.registradoEm = quando;
        this.registradoPor = quem;
    }
}
