package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.JornadaFuncionario;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.app.registro_ponto.servico.JornadaServico.NovaJornada;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JornadaServicoTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    /** Quarta-feira, 18 de novembro de 2026, ao meio-dia em São Paulo. */
    private static final Instant AGORA = Instant.parse("2026-11-18T15:00:00Z");

    private static final LocalDate HOJE = LocalDate.of(2026, 11, 18);
    private static final long ID = 7L;

    private JornadaFuncionarioRepositorio jornadas;
    private JornadaServico servico;
    private Funcionario funcionario;

    @BeforeEach
    void preparar() {
        jornadas = mock(JornadaFuncionarioRepositorio.class);
        servico =
                new JornadaServico(
                        jornadas,
                        new CalendarioServico(mock(FeriadoRepositorio.class)),
                        Clock.fixed(AGORA, SAO_PAULO),
                        org.mockito.Mockito.mock(FeriasServico.class));
        funcionario = new Funcionario("M1", "Pessoa Teste", "Comercial", 40);
        funcionario.setId(ID);
        vigenciasGravadas(
                new JornadaFuncionario(
                        ID, BigDecimal.valueOf(40), CalculoDaJornada.DESDE_SEMPRE, AGORA, "x"));
    }

    private void vigenciasGravadas(JornadaFuncionario... gravadas) {
        when(jornadas.findByFuncionarioIdOrderByVigenteDesdeAsc(ID)).thenReturn(List.of(gravadas));
    }

    private JornadaFuncionario gravada() {
        ArgumentCaptor<JornadaFuncionario> captor =
                ArgumentCaptor.forClass(JornadaFuncionario.class);
        verify(jornadas).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("nova carga com data no passado é recusada e nada é gravado")
    void dataPassadaRecusada() {
        assertThatThrownBy(() ->
                        servico.registrarNovaJornada(
                                funcionario,
                                new NovaJornada(BigDecimal.valueOf(30), null, HOJE.minusDays(1)),
                                "admin"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("passado não muda");
        verify(jornadas, never()).save(any());
    }

    @Test
    @DisplayName("carga fora de 1 a 60 horas é recusada")
    void cargaForaDoIntervalo() {
        assertThatThrownBy(() -> servico.validarNovaCarga(BigDecimal.valueOf(0), HOJE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servico.validarNovaCarga(BigDecimal.valueOf(61), HOJE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(servico.validarNovaCarga(BigDecimal.valueOf(1), HOJE)).isEqualTo(HOJE);
        assertThat(servico.validarNovaCarga(BigDecimal.valueOf(60), HOJE)).isEqualTo(HOJE);
    }

    @Test
    @DisplayName("sem data, a nova carga vale a partir de hoje e guarda quem alterou")
    void semDataValeHoje() {
        servico.registrarNovaJornada(
                funcionario, new NovaJornada(BigDecimal.valueOf(30), null, null), "admin");

        JornadaFuncionario nova = gravada();
        assertThat(nova.getVigenteDesde()).isEqualTo(HOJE);
        assertThat(nova.getCargaHorariaSemanal()).isEqualByComparingTo("30");
    }

    @Test
    @DisplayName("data futura é aceita e a carga de hoje não muda")
    void dataFutura() {
        LocalDate proximaSegunda = LocalDate.of(2026, 11, 23);
        servico.registrarNovaJornada(
                funcionario,
                new NovaJornada(BigDecimal.valueOf(30), null, proximaSegunda),
                "admin");

        assertThat(gravada().getVigenteDesde()).isEqualTo(proximaSegunda);
    }

    @Test
    @DisplayName("a mesma carga que já vale não cria vigência nova")
    void mesmaCargaNaoGrava() {
        servico.registrarNovaJornada(
                funcionario, new NovaJornada(BigDecimal.valueOf(40), null, HOJE), "admin");

        verify(jornadas, never()).save(any());
    }

    @Test
    @DisplayName("duas mudanças para a mesma data: vale a última, sem duplicar a vigência")
    void mesmaDataCorrige() {
        LocalDate amanha = HOJE.plusDays(1);
        JornadaFuncionario agendada =
                new JornadaFuncionario(ID, BigDecimal.valueOf(30), amanha, AGORA, "admin");
        vigenciasGravadas(
                new JornadaFuncionario(
                        ID, BigDecimal.valueOf(40), CalculoDaJornada.DESDE_SEMPRE, AGORA, "x"),
                agendada);
        when(jornadas.findByFuncionarioIdAndVigenteDesde(ID, amanha))
                .thenReturn(Optional.of(agendada));

        // Voltar a 40 na mesma data desfaz o agendamento (40 é o que já valeria).
        servico.registrarNovaJornada(
                funcionario, new NovaJornada(BigDecimal.valueOf(40), null, amanha), "admin");

        assertThat(agendada.getCargaHorariaSemanal()).isEqualByComparingTo("40");
        verify(jornadas, never()).save(any());
    }

    @Test
    @DisplayName("a próxima vigência é a primeira que começa depois de hoje")
    void proximaVigencia() {
        List<Vigencia> vigencias =
                List.of(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(44)),
                        new Vigencia(HOJE, BigDecimal.valueOf(40)),
                        new Vigencia(HOJE.plusDays(30), BigDecimal.valueOf(20)),
                        new Vigencia(HOJE.plusDays(5), BigDecimal.valueOf(30)));

        assertThat(servico.cargaDeHoje(vigencias)).isEqualByComparingTo("40");
        assertThat(servico.proximaVigencia(vigencias))
                .contains(new Vigencia(HOJE.plusDays(5), BigDecimal.valueOf(30)));
        assertThat(servico.proximaVigencia(vigencias.subList(0, 2))).isEmpty();
    }

    @Test
    @DisplayName("sem nenhuma vigência gravada, vale a carga do cadastro desde sempre")
    void semVigenciaUsaOCadastro() {
        vigenciasGravadas();

        assertThat(servico.vigenciasDe(funcionario))
                .containsExactly(
                        new Vigencia(CalculoDaJornada.DESDE_SEMPRE, BigDecimal.valueOf(40)));
    }

    @Test
    @DisplayName("sem vigência gravada, a nova carga grava antes a do cadastro como inicial")
    void semVigenciaGravaAInicial() {
        vigenciasGravadas();

        servico.registrarNovaJornada(
                funcionario,
                new NovaJornada(BigDecimal.valueOf(30), null, HOJE.plusDays(1)),
                "admin");

        ArgumentCaptor<JornadaFuncionario> captor =
                ArgumentCaptor.forClass(JornadaFuncionario.class);
        verify(jornadas, times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(
                        JornadaFuncionario::getVigenteDesde,
                        j -> j.getCargaHorariaSemanal().intValueExact())
                .containsExactly(
                        tuple(CalculoDaJornada.DESDE_SEMPRE, 40), tuple(HOJE.plusDays(1), 30));
    }

    @Test
    @DisplayName("a carga aceita até duas casas decimais, dentro de 1 a 60 horas")
    void cargaComDecimaisValida() {
        JornadaServico.validarCarga(new BigDecimal("42.5"));
        JornadaServico.validarCarga(new BigDecimal("37.75"));
        JornadaServico.validarCarga(new BigDecimal("42.50"));
        JornadaServico.validarCarga(new BigDecimal("1"));
        JornadaServico.validarCarga(new BigDecimal("60"));

        assertThatThrownBy(() -> JornadaServico.validarCarga(new BigDecimal("42.555")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("casas decimais");
        assertThatThrownBy(() -> JornadaServico.validarCarga(new BigDecimal("0.5")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("entre 1 e 60");
        assertThatThrownBy(() -> JornadaServico.validarCarga(new BigDecimal("60.01")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("entre 1 e 60");
        assertThatThrownBy(() -> JornadaServico.validarCarga(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("42,5 e 42,50 são a mesma carga: salvar sem mexer não cria vigência nova")
    void mesmaCargaComEscalaDiferenteNaoGeraVigencia() {
        vigenciasGravadas(
                new JornadaFuncionario(
                        ID, new BigDecimal("42.50"), CalculoDaJornada.DESDE_SEMPRE, AGORA, "x"));

        servico.registrarNovaJornada(
                funcionario, new NovaJornada(new BigDecimal("42.5"), null, HOJE), "admin");

        verify(jornadas, never()).save(any());
    }
}
