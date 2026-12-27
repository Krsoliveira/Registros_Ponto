package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dominio.HashMarcacao;
import com.app.registro_ponto.dto.BaterPontoRequestDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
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
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

/** NSR, hash encadeado, instantes com fuso e pré-condições da marcação (T4a da spec). */
class RegistroPontoNsrEHashTest {

    private static final long ID = 1L;
    private static final String MATRICULA = "M001";
    private static final String CPF = "52998224725";
    private static final String DOCUMENTO = "11222333000181";
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    /** 12:30:15 UTC = 09:30:15 em São Paulo (sem horário de verão desde 2019). */
    private static final Instant AGORA = Instant.parse("2026-11-21T12:30:15.123456789Z");

    private FuncionarioRepositorio funcionarios;
    private RegistroPontoRepositorio registros;
    private EstabelecimentoRepositorio estabelecimentos;
    private Funcionario funcionario;
    private Estabelecimento estabelecimento;
    private EntityManager entityManager;

    @BeforeEach
    void preparar() {
        funcionarios = mock(FuncionarioRepositorio.class);
        registros = mock(RegistroPontoRepositorio.class);
        estabelecimentos = mock(EstabelecimentoRepositorio.class);
        entityManager = mock(EntityManager.class);
        funcionario = new Funcionario(MATRICULA, "Maria Teste", "Comercial", 40);
        funcionario.setId(ID);
        funcionario.setCpf(CPF);
        estabelecimento = new Estabelecimento();
        estabelecimento.setId(7L);
        estabelecimento.setDocumento(DOCUMENTO);
        estabelecimento.setFuso(SAO_PAULO.getId());
        funcionario.setEstabelecimento(estabelecimento);
        when(funcionarios.findByMatricula(MATRICULA)).thenReturn(Optional.of(funcionario));
        when(funcionarios.findByMatriculaParaMarcar(MATRICULA))
                .thenReturn(Optional.of(funcionario));
        when(estabelecimentos.findByIdParaMarcar(7L)).thenReturn(Optional.of(estabelecimento));
        when(registros.findEfetivasDoFuncionario(eq(ID), any(), any())).thenReturn(List.of());
    }

    private RegistroPontoServico servicoCom(Clock relogio) {
        return new RegistroPontoServico(
                funcionarios,
                registros,
                estabelecimentos,
                relogio,
                entityManager,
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
    }

    private RegistroPontoServico servico() {
        return servicoCom(Clock.fixed(AGORA, SAO_PAULO));
    }

    private static BaterPontoRequestDTO entrada() {
        BaterPontoRequestDTO req = new BaterPontoRequestDTO();
        req.setTipoMarcacao("ENTRADA");
        return req;
    }

    private RegistroPonto marcar() {
        servico().baterPonto(MATRICULA, entrada());
        ArgumentCaptor<RegistroPonto> salvo = ArgumentCaptor.forClass(RegistroPonto.class);
        verify(registros).save(salvo.capture());
        return salvo.getValue();
    }

    @Test
    @DisplayName("a primeira marcação do estabelecimento recebe NSR 1 e encadeia no hash inicial")
    void primeiraMarcacao() {
        RegistroPonto r = marcar();

        assertThat(r.getNsr()).isEqualTo(1L);
        assertThat(r.getHashAnterior()).isEqualTo(HashMarcacao.HASH_INICIAL);
        assertThat(r.getVersaoHash()).isEqualTo((short) HashMarcacao.VERSAO);
        assertThat(r.getOrigem()).isEqualTo(RegistroPonto.Origem.NOVA);
        assertThat(r.getCpf()).isEqualTo(CPF);
        assertThat(r.getEstabelecimento()).isSameAs(estabelecimento);
    }

    @Test
    @DisplayName("o hash gravado é o da fórmula v1 sobre os campos da própria marcação")
    void hashDaMarcacao() {
        RegistroPonto r = marcar();

        String esperado =
                HashMarcacao.calcular(
                        new HashMarcacao.Dados(
                                1,
                                CPF,
                                r.getInstanteMarcacao(),
                                -180,
                                r.getInstanteGravacao(),
                                "ENTRADA",
                                DOCUMENTO,
                                HashMarcacao.HASH_INICIAL));
        assertThat(r.getHash()).isEqualTo(esperado).matches("[0-9a-f]{64}");
    }

    @Test
    @DisplayName("o estabelecimento avança o contador e o último hash junto com a marcação")
    void contadorAvanca() {
        RegistroPonto r = marcar();

        assertThat(estabelecimento.getNsrAtual()).isEqualTo(1L);
        assertThat(estabelecimento.getUltimoHash()).isEqualTo(r.getHash());
    }

    @Test
    @DisplayName("a marcação seguinte usa o próximo NSR e o hash da anterior")
    void encadeamento() {
        estabelecimento.avancarCadeia(41, "a".repeat(64));

        RegistroPonto r = marcar();

        assertThat(r.getNsr()).isEqualTo(42L);
        assertThat(r.getHashAnterior()).isEqualTo("a".repeat(64));
        assertThat(estabelecimento.getNsrAtual()).isEqualTo(42L);
    }

    @Test
    @DisplayName("CA-03: os dois instantes têm o fuso, em microssegundos, e a hora local acompanha")
    void instantesComFuso() {
        RegistroPonto r = marcar();

        assertThat(r.getFusoMinutos()).isEqualTo((short) -180);
        assertThat(r.getInstanteMarcacao()).isEqualTo(Instant.parse("2026-11-21T12:30:15.123456Z"));
        assertThat(r.getInstanteGravacao()).isEqualTo(Instant.parse("2026-11-21T12:30:15.123456Z"));
        assertThat(r.getHoraMarcacao())
                .isEqualTo(LocalDateTime.of(2026, 11, 21, 9, 30, 15, 123_456_000));
        assertThat(r.getHoraMarcacao())
                .isEqualTo(
                        LocalDateTime.ofInstant(r.getInstanteMarcacao(), ZoneOffset.ofHours(-3)));
    }

    @Test
    @DisplayName("CA-03: a gravação nunca é anterior à marcação, mesmo se o relógio voltar")
    void gravacaoNuncaAntesDaMarcacao() {
        Clock relogioQueVolta =
                new Clock() {
                    private int chamadas;

                    @Override
                    public ZoneId getZone() {
                        return SAO_PAULO;
                    }

                    @Override
                    public Clock withZone(ZoneId zone) {
                        return this;
                    }

                    @Override
                    public Instant instant() {
                        // Cada leitura é 5 s mais antiga que a anterior, qualquer que seja a ordem
                        // em
                        // que o código lê o relógio: a gravação sempre sairia antes da marcação.
                        return AGORA.minusSeconds(5L * chamadas++);
                    }
                };

        servicoCom(relogioQueVolta).baterPonto(MATRICULA, entrada());

        ArgumentCaptor<RegistroPonto> salvo = ArgumentCaptor.forClass(RegistroPonto.class);
        verify(registros).save(salvo.capture());
        assertThat(salvo.getValue().getInstanteGravacao())
                .isAfterOrEqualTo(salvo.getValue().getInstanteMarcacao());
    }

    @Test
    @DisplayName("o funcionário é bloqueado antes do estabelecimento: ordem fixa contra deadlock")
    void ordemDosBloqueios() {
        marcar();

        InOrder ordem = inOrder(funcionarios, estabelecimentos);
        ordem.verify(funcionarios).findByMatriculaParaMarcar(MATRICULA);
        ordem.verify(estabelecimentos).findByIdParaMarcar(7L);
    }

    @Test
    @DisplayName("CA-12: se a gravação falha não há confirmação e o contador não é consumido")
    void falhaNaGravacaoNaoConsomeONsr() {
        doThrow(new IllegalStateException("banco indisponível"))
                .when(registros)
                .save(any(RegistroPonto.class));

        assertThatThrownBy(() -> servico().baterPonto(MATRICULA, entrada()))
                .isInstanceOf(IllegalStateException.class);

        assertThat(estabelecimento.getNsrAtual()).isZero();
        assertThat(estabelecimento.getUltimoHash()).isEqualTo(HashMarcacao.HASH_INICIAL);
    }

    @Test
    @DisplayName("sem CPF não se marca ponto e nada é gravado")
    void semCpf() {
        funcionario.setCpf(null);

        assertThatThrownBy(() -> servico().baterPonto(MATRICULA, entrada()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Cadastro incompleto: o funcionário não tem CPF.");
        verify(registros, never()).save(any());
        assertThat(estabelecimento.getNsrAtual()).isZero();
    }

    @Test
    @DisplayName("sem estabelecimento ou com estabelecimento inativo não se marca ponto")
    void semEstabelecimentoAtivo() {
        funcionario.setEstabelecimento(null);
        assertThatThrownBy(() -> servico().baterPonto(MATRICULA, entrada()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "Cadastro incompleto: o funcionário não está vinculado a um estabelecimento ativo.");

        estabelecimento.setAtivo(false);
        funcionario.setEstabelecimento(estabelecimento);
        assertThatThrownBy(() -> servico().baterPonto(MATRICULA, entrada()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("estabelecimento ativo");

        verify(registros, never()).save(any());
    }

    @Test
    @DisplayName("a mensagem de cadastro incompleto não traz o CPF nem outro dado pessoal")
    void mensagemSemDadoPessoal() {
        funcionario.setEstabelecimento(null);

        assertThatThrownBy(() -> servico().baterPonto(MATRICULA, entrada()))
                .satisfies(e ->
                        assertThat(e.getMessage())
                                .doesNotContain(CPF)
                                .doesNotContain("Maria")
                                .doesNotContain(MATRICULA));
    }

    @Test
    @DisplayName("o \"hoje\" das marcações segue a zona de negócio, não a do servidor")
    void hojeNaZonaDeNegocio() {
        // 02:30 UTC de 21/11 ainda é 23:30 de 20/11 em São Paulo
        Instant madrugadaEmUtc = Instant.parse("2026-11-21T02:30:00Z");

        servicoCom(Clock.fixed(madrugadaEmUtc, SAO_PAULO)).getTiposDisponiveis(MATRICULA);

        ArgumentCaptor<LocalDateTime> inicio = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(registros).findEfetivasDoFuncionario(eq(ID), inicio.capture(), any());
        assertThat(inicio.getValue()).isEqualTo(LocalDate.of(2026, 11, 20).atStartOfDay());
    }

    @Test
    @DisplayName("recarrega o estabelecimento depois de bloqueá-lo, senão o contador chega velho")
    void recarregaDepoisDoBloqueio() {
        marcar();

        InOrder ordem = inOrder(estabelecimentos, entityManager);
        ordem.verify(estabelecimentos).findByIdParaMarcar(7L);
        ordem.verify(entityManager).refresh(estabelecimento);
    }
}
