package com.app.registro_ponto.dto;

import java.util.List;

/** Uma página de resultados, com o total para a tela paginar. */
public record PaginaDTO<T>(List<T> itens, int pagina, int tamanho, long total, int totalPaginas) {}
