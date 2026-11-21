package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.EstabelecimentoDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class EstabelecimentoServicoTest {

    private static final String CNPJ_VALIDO = "11222333000181";

    private EstabelecimentoRepositorio repositorio;
    private EstabelecimentoServico servico;

    @BeforeEach
    void preparar() {
        repositorio = mock(EstabelecimentoRepositorio.class);
        Clock relogio =
                Clock.fixed(Instant.parse("2026-03-02T15:00:00Z"), ZoneId.of("America/Sao_Paulo"));
        servico = new EstabelecimentoServico(repositorio, relogio);
        when(repositorio.save(any(Estabelecimento.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static EstabelecimentoDTO pedido(String nome, String documento) {
        EstabelecimentoDTO dto = new EstabelecimentoDTO();
        dto.setNome(nome);
        dto.setDocumento(documento);
        return dto;
    }

    @Test
    @DisplayName("cria guardando o documento sem pontuação e o nome sem espaços nas pontas")
    void criaNormalizando() {
        EstabelecimentoDTO criado = servico.criar(pedido("  Matriz  ", "11.222.333/0001-81"));

        assertThat(criado.getDocumento()).isEqualTo(CNPJ_VALIDO);
        assertThat(criado.getNome()).isEqualTo("Matriz");
        assertThat(criado.getAtivo()).isTrue();
    }

    @Test
    @DisplayName("recusa nome vazio, nome longo demais e documento inválido sem gravar")
    void recusaEntradasInvalidas() {
        assertThatThrownBy(() -> servico.criar(pedido("  ", CNPJ_VALIDO)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome do estabelecimento é obrigatório.");
        assertThatThrownBy(() -> servico.criar(pedido("x".repeat(161), CNPJ_VALIDO)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Nome do estabelecimento longo demais.");
        assertThatThrownBy(() -> servico.criar(pedido("Matriz", "11222333000180")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Documento do empregador inválido");

        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("recusa endereço longo demais")
    void recusaEnderecoLongo() {
        EstabelecimentoDTO dto = pedido("Matriz", CNPJ_VALIDO);
        dto.setEndereco("x".repeat(256));

        assertThatThrownBy(() -> servico.criar(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Endereço longo demais.");
    }

    @Test
    @DisplayName("recusa documento que já pertence a outro estabelecimento")
    void recusaDocumentoRepetido() {
        when(repositorio.findByDocumento(CNPJ_VALIDO))
                .thenReturn(Optional.of(new Estabelecimento()));

        assertThatThrownBy(() -> servico.criar(pedido("Matriz", CNPJ_VALIDO)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Já existe estabelecimento com esse documento.");
    }

    @Test
    @DisplayName("a listagem nunca pede mais de 100 por página, por maior que seja o pedido")
    void tetoDaPagina() {
        when(repositorio.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        servico.listar(0, 100_000);

        ArgumentCaptor<Pageable> pagina = ArgumentCaptor.forClass(Pageable.class);
        verify(repositorio).findAll(pagina.capture());
        assertThat(pagina.getValue().getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("tamanho zero ou negativo e página negativa são corrigidos, não quebram")
    void pedidosAbsurdos() {
        Page<Estabelecimento> vazia = new PageImpl<>(List.of());
        when(repositorio.findAll(any(Pageable.class))).thenReturn(vazia);

        servico.listar(-5, -1);

        ArgumentCaptor<Pageable> pagina = ArgumentCaptor.forClass(Pageable.class);
        verify(repositorio).findAll(pagina.capture());
        assertThat(pagina.getValue().getPageSize()).isEqualTo(1);
        assertThat(pagina.getValue().getPageNumber()).isZero();
    }

    @Test
    @DisplayName("sem fuso informado o estabelecimento nasce na zona de negócio")
    void fusoPadrao() {
        assertThat(servico.criar(pedido("Matriz", CNPJ_VALIDO)).getFuso())
                .isEqualTo("America/Sao_Paulo");
    }

    @Test
    @DisplayName("aceita informar a própria zona de negócio")
    void fusoIgualAZonaDeNegocio() {
        EstabelecimentoDTO dto = pedido("Matriz", CNPJ_VALIDO);
        dto.setFuso("America/Sao_Paulo");

        assertThat(servico.criar(dto).getFuso()).isEqualTo("America/Sao_Paulo");
    }

    @Test
    @DisplayName("recusa outra zona nesta versão, com mensagem que diz qual é a aceita")
    void fusoDiferenteERecusado() {
        EstabelecimentoDTO dto = pedido("Matriz", CNPJ_VALIDO);
        dto.setFuso("America/Manaus");

        assertThatThrownBy(() -> servico.criar(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "Nesta versão o fuso do estabelecimento precisa ser America/Sao_Paulo.");
        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("recusa zona que não existe")
    void fusoInvalido() {
        EstabelecimentoDTO dto = pedido("Matriz", CNPJ_VALIDO);
        dto.setFuso("Marte/Olympus");

        assertThatThrownBy(() -> servico.criar(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Fuso inválido.");
    }
}
