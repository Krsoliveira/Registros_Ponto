package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.BaterPontoRequestDTO;
import com.app.registro_ponto.dto.ResumoDTO;
import com.app.registro_ponto.dto.TiposDisponiveisDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RegistroPontoServicoTest {

    private static final long ID = 1L;
    private static final String MATRICULA = "M001";
    private static final LocalDate DIA = LocalDate.of(2026, 3, 2);

    private FuncionarioRepositorio funcionarios;
    private RegistroPontoRepositorio registros;
    private RegistroPontoServico servico;
    private EstabelecimentoRepositorio estabelecimentos;
    private Funcionario funcionario;

    @BeforeEach
    void preparar() {
        funcionarios = mock(FuncionarioRepositorio.class);
        registros = mock(RegistroPontoRepositorio.class);
        estabelecimentos = mock(EstabelecimentoRepositorio.class);
        Clock relogio =
                Clock.fixed(Instant.parse("2026-03-02T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        servico =
                new RegistroPontoServico(
                        funcionarios,
                        registros,
                        estabelecimentos,
                        relogio,
                        mock(EntityManager.class),
                        new MarcacoesEfetivas(
                                registros,
                                mock(TratamentoMarcacaoRepositorio.class),
                                mock(
                                        com.app.registro_ponto.repositorio
                                                .DesconsideracaoMarcacaoRepositorio.class)),
                        new JornadaServico(
                                mock(JornadaFuncionarioRepositorio.class),
                                new CalendarioServico(mock(FeriadoRepositorio.class)),
                                relogio,
                                org.mockito.Mockito.mock(FeriasServico.class)));
        funcionario = new Funcionario(MATRICULA, "Maria Teste", "Comercial", 40);
        funcionario.setId(ID);
        funcionario.setCpf("52998224725");
        Estabelecimento estabelecimento = new Estabelecimento();
        estabelecimento.setId(7L);
        estabelecimento.setDocumento("11222333000181");
        estabelecimento.setFuso("America/Sao_Paulo");
        funcionario.setEstabelecimento(estabelecimento);
        when(estabelecimentos.findByIdParaMarcar(7L)).thenReturn(Optional.of(estabelecimento));
        when(funcionarios.findByMatricula(MATRICULA)).thenReturn(Optional.of(funcionario));
        when(funcionarios.findByMatriculaParaMarcar(MATRICULA))
                .thenReturn(Optional.of(funcionario));
    }

    private static RegistroPonto marcacao(TipoMarcacao tipo, LocalDate dia, int hora, int minuto) {
        RegistroPonto r = new RegistroPonto();
        r.setTipoMarcacao(tipo);
        r.setHoraMarcacao(LocalDateTime.of(dia, LocalTime.of(hora, minuto)));
        return r;
    }

    private static RegistroPonto marcacao(TipoMarcacao tipo, int hora, int minuto) {
        return marcacao(tipo, DIA, hora, minuto);
    }

    private void marcacoesDeHoje(RegistroPonto... marcacoes) {
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any()))
                .thenReturn(List.of(marcacoes));
    }

    private List<String> tiposOferecidos() {
        return servico.getTiposDisponiveis(MATRICULA).getTipos().stream()
                .map(TiposDisponiveisDTO.TipoDisponivel::getTipo)
                .toList();
    }

    @Test
    @DisplayName("dia completo com intervalo soma só os períodos trabalhados")
    void diaCompletoComIntervalo() {
        List<RegistroPonto> dia =
                new ArrayList<>(
                        List.of(
                                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                                marcacao(TipoMarcacao.SAIDA_INTERVALO, 12, 0),
                                marcacao(TipoMarcacao.RETORNO_INTERVALO, 13, 0),
                                marcacao(TipoMarcacao.SAIDA_FINAL, 17, 0)));

        assertThat(servico.calcularHorasDia(dia)).isEqualTo(8.0);
    }

    @Test
    @DisplayName("marcações fora de ordem na lista dão o mesmo total")
    void marcacoesForaDeOrdem() {
        List<RegistroPonto> dia =
                new ArrayList<>(
                        List.of(
                                marcacao(TipoMarcacao.SAIDA_FINAL, 17, 0),
                                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                                marcacao(TipoMarcacao.RETORNO_INTERVALO, 13, 0),
                                marcacao(TipoMarcacao.SAIDA_INTERVALO, 12, 0)));

        assertThat(servico.calcularHorasDia(dia)).isEqualTo(8.0);
    }

    @Test
    @DisplayName("entrada sem saída não soma horas")
    void entradaSemSaida() {
        List<RegistroPonto> dia = new ArrayList<>(List.of(marcacao(TipoMarcacao.ENTRADA, 8, 0)));

        assertThat(servico.calcularHorasDia(dia)).isZero();
    }

    @Test
    @DisplayName("saída sem entrada anterior é ignorada")
    void saidaSemEntrada() {
        List<RegistroPonto> dia =
                new ArrayList<>(List.of(marcacao(TipoMarcacao.SAIDA_FINAL, 17, 0)));

        assertThat(servico.calcularHorasDia(dia)).isZero();
    }

    @Test
    @DisplayName("horas do dia são arredondadas para duas casas")
    void arredondaDuasCasas() {
        List<RegistroPonto> dia =
                new ArrayList<>(
                        List.of(
                                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                                marcacao(TipoMarcacao.SAIDA_FINAL, 8, 20)));

        assertThat(servico.calcularHorasDia(dia)).isEqualTo(0.33);
    }

    @Test
    @DisplayName("total soma cada dia separadamente")
    void totalSomaDias() {
        List<RegistroPonto> doisDias =
                List.of(
                        marcacao(TipoMarcacao.ENTRADA, DIA, 8, 0),
                        marcacao(TipoMarcacao.SAIDA_FINAL, DIA, 12, 0),
                        marcacao(TipoMarcacao.ENTRADA, DIA.plusDays(1), 9, 0),
                        marcacao(TipoMarcacao.SAIDA_FINAL, DIA.plusDays(1), 11, 30));

        assertThat(servico.calcularTotalHoras(doisDias)).isEqualTo(6.5);
    }

    @Test
    @DisplayName("turno nunca iniciado só oferece Entrada")
    void semMarcacoesOfereceEntrada() {
        marcacoesDeHoje();

        TiposDisponiveisDTO dto = servico.getTiposDisponiveis(MATRICULA);

        assertThat(tiposOferecidos()).containsExactly("ENTRADA");
        assertThat(dto.isDentroDoTrabalho()).isFalse();
        assertThat(dto.isTurnoEncerrado()).isFalse();
    }

    @Test
    @DisplayName("depois da entrada oferece intervalo, intermediária e saída final")
    void aposEntrada() {
        marcacoesDeHoje(marcacao(TipoMarcacao.ENTRADA, 8, 0));

        assertThat(tiposOferecidos())
                .containsExactly("SAIDA_INTERVALO", "SAIDA_INTERMEDIARIA", "SAIDA_FINAL");
        assertThat(servico.getTiposDisponiveis(MATRICULA).isDentroDoTrabalho()).isTrue();
    }

    @Test
    @DisplayName("depois da saída para o intervalo só oferece o retorno")
    void aposSaidaIntervalo() {
        marcacoesDeHoje(
                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                marcacao(TipoMarcacao.SAIDA_INTERVALO, 12, 0));

        assertThat(tiposOferecidos()).containsExactly("RETORNO_INTERVALO");
        assertThat(servico.getTiposDisponiveis(MATRICULA).isDentroDoTrabalho()).isFalse();
    }

    @Test
    @DisplayName("intervalo já usado não é oferecido de novo")
    void intervaloNaoRepete() {
        marcacoesDeHoje(
                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                marcacao(TipoMarcacao.SAIDA_INTERVALO, 12, 0),
                marcacao(TipoMarcacao.RETORNO_INTERVALO, 13, 0));

        assertThat(tiposOferecidos()).containsExactly("SAIDA_INTERMEDIARIA", "SAIDA_FINAL");
    }

    @Test
    @DisplayName("depois da saída intermediária só oferece o retorno intermediário")
    void aposSaidaIntermediaria() {
        marcacoesDeHoje(
                marcacao(TipoMarcacao.ENTRADA, 8, 0),
                marcacao(TipoMarcacao.SAIDA_INTERMEDIARIA, 10, 0));

        assertThat(tiposOferecidos()).containsExactly("RETORNO_INTERMEDIARIO");
    }

    @Test
    @DisplayName("depois da saída final o turno está encerrado e nada é oferecido")
    void turnoEncerrado() {
        marcacoesDeHoje(
                marcacao(TipoMarcacao.ENTRADA, 8, 0), marcacao(TipoMarcacao.SAIDA_FINAL, 17, 0));

        TiposDisponiveisDTO dto = servico.getTiposDisponiveis(MATRICULA);

        assertThat(dto.getTipos()).isEmpty();
        assertThat(dto.isTurnoEncerrado()).isTrue();
    }

    @Test
    @DisplayName("matrícula inexistente é recusada")
    void funcionarioInexistente() {
        when(funcionarios.findByMatricula("X")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servico.getTiposDisponiveis("X"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
    }

    @Test
    @DisplayName("bater ponto segura a linha do funcionário para serializar as marcações")
    void baterPontoBloqueiaOFuncionario() {
        marcacoesDeHoje();
        BaterPontoRequestDTO req = new BaterPontoRequestDTO();
        req.setTipoMarcacao("ENTRADA");

        servico.baterPonto(MATRICULA, req);

        verify(funcionarios).findByMatriculaParaMarcar(MATRICULA);
    }

    @Test
    @DisplayName("bater ponto de matrícula inexistente é recusado sem gravar")
    void baterPontoDeFuncionarioInexistente() {
        BaterPontoRequestDTO req = new BaterPontoRequestDTO();
        req.setTipoMarcacao("ENTRADA");

        assertThatThrownBy(() -> servico.baterPonto("X", req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
        verify(registros, never()).save(any());
    }

    @Test
    @DisplayName("bater a entrada grava a marcação e devolve a confirmação")
    void baterEntrada() {
        marcacoesDeHoje();
        BaterPontoRequestDTO req = new BaterPontoRequestDTO();
        req.setTipoMarcacao("ENTRADA");
        req.setNomeLocal("Matriz");

        String mensagem = servico.baterPonto(MATRICULA, req);

        ArgumentCaptor<RegistroPonto> salvo = ArgumentCaptor.forClass(RegistroPonto.class);
        verify(registros).save(salvo.capture());
        assertThat(salvo.getValue().getTipoMarcacao()).isEqualTo(TipoMarcacao.ENTRADA);
        assertThat(salvo.getValue().getFuncionario()).isSameAs(funcionario);
        assertThat(mensagem).startsWith("Entrada registrada para Maria Teste").endsWith("Matriz");
    }

    @Test
    @DisplayName("tipo fora da sequência permitida é recusado sem gravar")
    void tipoNaoPermitido() {
        marcacoesDeHoje();
        BaterPontoRequestDTO req = new BaterPontoRequestDTO();
        req.setTipoMarcacao("SAIDA_FINAL");

        assertThatThrownBy(() -> servico.baterPonto(MATRICULA, req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("não permitida neste momento");
        verify(registros, never()).save(any());
    }

    @Test
    @DisplayName("tipo inexistente ou nulo é recusado sem gravar")
    void tipoInvalido() {
        marcacoesDeHoje();
        BaterPontoRequestDTO inexistente = new BaterPontoRequestDTO();
        inexistente.setTipoMarcacao("ALMOCO");
        BaterPontoRequestDTO nulo = new BaterPontoRequestDTO();

        assertThatThrownBy(() -> servico.baterPonto(MATRICULA, inexistente))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tipo de marcação inválido");
        assertThatThrownBy(() -> servico.baterPonto(MATRICULA, nulo))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Tipo de marcação inválido");
        verify(registros, never()).save(any());
    }

    @Test
    @DisplayName("horas extras só contam o que passa da carga semanal do período")
    void horasExtrasDoPeriodo() {
        LocalDateTime inicio = LocalDateTime.of(DIA, LocalTime.MIN);
        LocalDateTime fim = inicio.plusDays(14);
        List<RegistroPonto> doze = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            doze.add(marcacao(TipoMarcacao.ENTRADA, DIA.plusDays(i), 8, 0));
            doze.add(marcacao(TipoMarcacao.SAIDA_FINAL, DIA.plusDays(i), 16, 0));
        }
        when(registros.findEfetivasDoFuncionario(ID, inicio, fim)).thenReturn(doze);

        ResumoDTO resumo = servico.gerarResumo(MATRICULA, inicio, fim, 0.0);

        assertThat(resumo.getTotalHoras()).isEqualTo(96.0);
        // 2 semanas x 40h = 80h; 96h - 80h = 16h extras
        assertThat(resumo.getHorasExtras()).isEqualTo(16.0);
    }

    @Test
    @DisplayName("sem excesso de carga as horas extras são zero, nunca negativas")
    void semHorasExtras() {
        LocalDateTime inicio = LocalDateTime.of(DIA, LocalTime.MIN);
        LocalDateTime fim = inicio.plusDays(7);
        when(registros.findEfetivasDoFuncionario(ID, inicio, fim)).thenReturn(List.of());

        ResumoDTO resumo = servico.gerarResumo(MATRICULA, inicio, fim, 0.0);

        assertThat(resumo.getHorasExtras()).isZero();
    }
}
