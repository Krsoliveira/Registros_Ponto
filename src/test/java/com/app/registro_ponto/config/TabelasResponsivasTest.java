package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

/**
 * No celular, tabela larga não pode rolar por dentro do painel (escondia o Local e os botões de
 * ação): ela vira uma lista de cartões. O CSS não pode voltar a forçar largura mínima na tabela, e
 * o script que rotula as células precisa estar carregado antes do dashboard.
 */
class TabelasResponsivasTest {

    private static String ler(String caminho) throws IOException {
        return StreamUtils.copyToString(
                new ClassPathResource(caminho).getInputStream(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("o CSS empilha as tabelas no celular e não força largura mínima nelas")
    void cssEmpilhaAsTabelas() throws IOException {
        String css = ler("static/css/style.css");

        assertThat(css).contains(".tabela-empilhada").contains("attr(data-label)");
        assertThat(css).doesNotContain("min-width: 36rem");
    }

    @Test
    @DisplayName("o script das tabelas é carregado antes do dashboard")
    void scriptCarregadoAntesDoDashboard() throws IOException {
        String html = ler("static/dashboard.html");

        int tabelas = html.indexOf("js/tabelas-responsivas.js");
        int dashboard = html.indexOf("js/dashboard.js");
        assertThat(tabelas).isPositive();
        assertThat(tabelas).isLessThan(dashboard);
    }
}
