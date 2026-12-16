package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.DeclaracaoDePeriodoDTO;
import com.app.registro_ponto.dto.ResultadoDeclaracaoPeriodoDTO;
import com.app.registro_ponto.modelo.Escala;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.EscalaRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * RN-05 da declaração de período: o dia só é preenchido se os quatro horários da escala já
 * passaram. Com o relógio fixo, "hoje" é sempre o mesmo e o teste não depende da hora em que roda.
 */
@ExtendWith(MockitoExtension.class)
class DeclaracaoDePeriodoRelogioTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDate HOJE = LocalDate.of(2026, 12, 16);
    private static final long ESCALA = 7L;
    private static final long ESTABELECIMENTO = 3L;
    private static final String JUSTIFICATIVA = "Esqueci de marcar o dia por causa de uma reunião";

    @Mock private FuncionarioRepositorio funcionarios;
    @Mock private TratamentoMarcacaoRepositorio tratamentos;
    @Mock private MarcacoesEfetivas efetivas;
    @Mock private TrilhaServico trilha;
    @Mock private RegistroPontoServico registroPontoServico;
    @Mock private EscalaRepositorio escalas;
    @Mock private JornadaServico jornada;

    private InclusaoDeMarcacaoServico servico;
    private Usuario ator;

    @BeforeEach
    void setUp() {
        // 10:00 de hoje: o expediente de 08:00 a 17:00 ainda não terminou.
        Clock relogio = Clock.fixed(HOJE.atTime(10, 0).atZone(ZONA).toInstant(), ZONA);
        servico =
                new InclusaoDeMarcacaoServico(
                        true,
                        relogio,
                        funcionarios,
                        tratamentos,
                        efetivas,
                        trilha,
                        registroPontoServico,
                        escalas,
                        jornada);
        Estabelecimento estabelecimento = new Estabelecimento();
        estabelecimento.setId(ESTABELECIMENTO);
        Funcionario funcionario = new Funcionario("M1", "Fulano de Teste", "MANHA", 44);
        funcionario.setId(1L);
        funcionario.setEstabelecimento(estabelecimento);
        ator = new Usuario();
        ator.setFuncionario(funcionario);

        when(funcionarios.findByIdParaMarcar(1L)).thenReturn(Optional.of(funcionario));
        when(jornada.diasDeTrabalho(any(Funcionario.class), any(), any())).thenReturn(d -> true);
        when(efetivas.doFuncionario(any(), any(), any())).thenReturn(List.of());
        when(escalas.findByIdAndEstabelecimentoIdAndAtivaTrue(ESCALA, ESTABELECIMENTO))
                .thenReturn(
                        Optional.of(
                                new Escala(
                                        ESTABELECIMENTO,
                                        "Comercial",
                                        LocalTime.of(8, 0),
                                        LocalTime.of(12, 0),
                                        LocalTime.of(13, 0),
                                        LocalTime.of(17, 0))));
    }

    @Test
    @DisplayName("RN-05: hoje, com o expediente ainda em curso, o dia é pulado e nada é gravado")
    void hojeAindaNaoPassou() {
        ResultadoDeclaracaoPeriodoDTO resultado = servico.declararPeriodo(ator, pedido(HOJE));

        assertThat(resultado.inclusoes()).isZero();
        assertThat(resultado.diasPreenchidos()).isEmpty();
        assertThat(resultado.diasIgnorados())
                .containsExactly("16/12/2026: horário da escala ainda não passou");
        verify(tratamentos, never()).save(any());
    }

    @Test
    @DisplayName("RN-05: ontem, com os quatro horários já passados, grava as quatro marcações")
    void ontemJaPassou() {
        when(tratamentos.save(any(TratamentoMarcacao.class))).thenAnswer(i -> i.getArgument(0));

        ResultadoDeclaracaoPeriodoDTO resultado =
                servico.declararPeriodo(ator, pedido(HOJE.minusDays(1)));

        assertThat(resultado.inclusoes()).isEqualTo(4);
        assertThat(resultado.diasPreenchidos()).containsExactly("15/12/2026");
        assertThat(resultado.diasIgnorados()).isEmpty();
    }

    private static DeclaracaoDePeriodoDTO pedido(LocalDate dia) {
        return new DeclaracaoDePeriodoDTO(ESCALA, dia, dia, JUSTIFICATIVA);
    }
}
