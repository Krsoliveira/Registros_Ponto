package com.app.registro_ponto.servico;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;

/**
 * Regra única das listagens da API: tamanho máximo de página e o total no cabeçalho. O corpo
 * continua sendo o array de sempre (o contrato só cresce): quem não manda {@code pagina} nem {@code
 * tamanho} recebe a primeira página, limitada ao teto, e lê o total em {@code X-Total-Count}.
 */
public final class PaginacaoDaApi {

    public static final int TAMANHO_MAXIMO = 200;
    public static final String CABECALHO_TOTAL = "X-Total-Count";

    private PaginacaoDaApi() {}

    /** Página pedida, com o tamanho forçado entre 1 e o teto e a página nunca negativa. */
    public static PageRequest pedido(int pagina, int tamanho, Sort ordem) {
        int tamanhoLimitado = Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO);
        return PageRequest.of(Math.max(pagina, 0), tamanhoLimitado, ordem);
    }

    public static PageRequest pedido(int pagina, int tamanho) {
        return pedido(pagina, tamanho, Sort.unsorted());
    }

    /** Resposta 200 com o array da página e o total de itens no cabeçalho. */
    public static <T> ResponseEntity<List<T>> resposta(Page<T> pagina) {
        return ResponseEntity.ok()
                .header(CABECALHO_TOTAL, String.valueOf(pagina.getTotalElements()))
                .body(pagina.getContent());
    }
}
