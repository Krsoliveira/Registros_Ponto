package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.CompensacaoRequestDTO;
import com.app.registro_ponto.modelo.Compensacao;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.repositorio.CompensacaoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CompensacaoServicoTest {

    private static final String MATRICULA = "M001";

    private CompensacaoRepositorio compensacoes;
    private CompensacaoServico servico;

    @BeforeEach
    void preparar() {
        compensacoes = mock(CompensacaoRepositorio.class);
        FuncionarioRepositorio funcionarios = mock(FuncionarioRepositorio.class);
        Clock relogio =
                Clock.fixed(Instant.parse("2026-03-15T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        servico = new CompensacaoServico(compensacoes, funcionarios, relogio);
        Funcionario f = new Funcionario(MATRICULA, "Maria Teste", "Comercial", 40);
        f.setId(1L);
        when(funcionarios.findByMatricula(MATRICULA)).thenReturn(Optional.of(f));
        when(compensacoes.save(any(Compensacao.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static CompensacaoRequestDTO pedidoValido() {
        CompensacaoRequestDTO req = new CompensacaoRequestDTO();
        req.setMotivo("Consulta médica");
        req.setHorasCompensadas(2.0);
        req.setTipo("CHEGAR_TARDE");
        req.setDataCompensacao("15/03/2026");
        return req;
    }

    @Test
    @DisplayName("pedido válido grava a compensação do funcionário")
    void pedidoValidoGravaACompensacao() {
        Compensacao salva = servico.registrar(MATRICULA, pedidoValido());

        assertThat(salva.getMotivo()).isEqualTo("Consulta médica");
        assertThat(salva.getHorasCompensadas()).isEqualTo(2.0);
        assertThat(salva.getTipo()).isEqualTo(Compensacao.TipoCompensacao.CHEGAR_TARDE);
        assertThat(salva.getDataCompensacao()).isEqualTo(LocalDate.of(2026, 3, 15));
    }

    @Test
    @DisplayName("a criação usa o horário do relógio da aplicação")
    void horarioDeCriacaoUsaRelogio() {
        assertThat(servico.registrar(MATRICULA, pedidoValido()).getCriadoEm())
                .isEqualTo(LocalDateTime.of(2026, 3, 15, 12, 0));
    }

    @Test
    @DisplayName("aceita a data no formato ISO além de dd/MM/yyyy")
    void dataIso() {
        CompensacaoRequestDTO req = pedidoValido();
        req.setDataCompensacao("2026-03-15");

        assertThat(servico.registrar(MATRICULA, req).getDataCompensacao())
                .isEqualTo(LocalDate.of(2026, 3, 15));
    }

    @ParameterizedTest(name = "{0} hora(s) é aceita")
    @ValueSource(doubles = {0.5, 1.0, 11.5, 12.0})
    void limitesAceitos(double horas) {
        CompensacaoRequestDTO req = pedidoValido();
        req.setHorasCompensadas(horas);

        assertThat(servico.registrar(MATRICULA, req).getHorasCompensadas()).isEqualTo(horas);
    }

    @ParameterizedTest(name = "{0} hora(s) é recusada")
    @ValueSource(doubles = {0.0, 0.25, 0.75, 12.5, 13.0, -1.0})
    void horasRecusadas(double horas) {
        CompensacaoRequestDTO req = pedidoValido();
        req.setHorasCompensadas(horas);

        assertThatThrownBy(() -> servico.registrar(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("múltiplo de 0,5");
        verify(compensacoes, never()).save(any());
    }

    @Test
    @DisplayName("horas ausentes são recusadas")
    void horasNulas() {
        CompensacaoRequestDTO req = pedidoValido();
        req.setHorasCompensadas(null);

        assertThatThrownBy(() -> servico.registrar(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "motivo \"{0}\" é recusado")
    @ValueSource(strings = {"", "   "})
    void motivoVazio(String motivo) {
        CompensacaoRequestDTO req = pedidoValido();
        req.setMotivo(motivo);

        assertThatThrownBy(() -> servico.registrar(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Motivo é obrigatório.");
    }

    @Test
    @DisplayName("tipo desconhecido é recusado")
    void tipoInvalido() {
        CompensacaoRequestDTO req = pedidoValido();
        req.setTipo("FOLGA");

        assertThatThrownBy(() -> servico.registrar(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tipo de compensação inválido");
    }

    @Test
    @DisplayName("data ilegível é recusada")
    void dataInvalida() {
        CompensacaoRequestDTO req = pedidoValido();
        req.setDataCompensacao("ontem");

        assertThatThrownBy(() -> servico.registrar(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Data inválida");
    }

    @Test
    @DisplayName("matrícula inexistente é recusada")
    void funcionarioInexistente() {
        assertThatThrownBy(() -> servico.registrar("X", pedidoValido()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
        ArgumentCaptor<Compensacao> nada = ArgumentCaptor.forClass(Compensacao.class);
        verify(compensacoes, never()).save(nada.capture());
    }
}
