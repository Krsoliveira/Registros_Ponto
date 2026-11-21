package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class PaginacaoDaApiTest {

    @Test
    @DisplayName("o tamanho fica entre 1 e o teto, e a página nunca é negativa")
    void limites() {
        assertThat(PaginacaoDaApi.pedido(0, 100_000).getPageSize())
                .isEqualTo(PaginacaoDaApi.TAMANHO_MAXIMO);
        assertThat(PaginacaoDaApi.pedido(0, 0).getPageSize()).isEqualTo(1);
        assertThat(PaginacaoDaApi.pedido(0, -5).getPageSize()).isEqualTo(1);
        assertThat(PaginacaoDaApi.pedido(-3, 10).getPageNumber()).isZero();
        assertThat(PaginacaoDaApi.pedido(2, 50).getPageNumber()).isEqualTo(2);
        assertThat(PaginacaoDaApi.pedido(0, Integer.MAX_VALUE).getPageSize())
                .isEqualTo(PaginacaoDaApi.TAMANHO_MAXIMO);
    }

    @Test
    @DisplayName("a ordem pedida é mantida")
    void ordem() {
        assertThat(PaginacaoDaApi.pedido(0, 10, Sort.by("nome").ascending()).getSort())
                .isEqualTo(Sort.by("nome").ascending());
    }

    @Test
    @DisplayName("a resposta é o array da página com o total no cabeçalho")
    void resposta() {
        var pagina = new PageImpl<>(List.of("a", "b"), PageRequest.of(0, 2), 57);

        var resposta = PaginacaoDaApi.resposta(pagina);

        assertThat(resposta.getBody()).containsExactly("a", "b");
        assertThat(resposta.getHeaders().getFirst(PaginacaoDaApi.CABECALHO_TOTAL)).isEqualTo("57");
    }
}
