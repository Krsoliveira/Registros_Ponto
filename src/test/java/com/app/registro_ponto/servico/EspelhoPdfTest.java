package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.dominio.PadraoDeJornada;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EspelhoPdfTest {

    private static final YearMonth MES = YearMonth.of(2026, 11);
    private static final LocalDateTime EMISSAO = LocalDateTime.of(2026, 12, 20, 10, 30);

    private static EspelhoMensal espelho(
            EspelhoMensal.Identificacao id, List<EspelhoMensal.Dia> dias, boolean parcial) {
        return new EspelhoMensal(
                id, MES, EMISSAO, parcial, dias, new EspelhoMensal.Totais(8.83, 8, 0.83, 2, -1.5));
    }

    private static EspelhoMensal.Identificacao completa() {
        return new EspelhoMensal.Identificacao(
                "Unidade Centro",
                "11222333000181",
                7L,
                "Ana de Teste",
                "F1001",
                "12345678909",
                "Analista",
                LocalDate.of(2026, 1, 5),
                "Comercial",
                new BigDecimal("38.50"),
                new PadraoDeJornada(List.of(660, 0), LocalDate.of(2026, 1, 5), true));
    }

    private static EspelhoMensal.Identificacao vazia() {
        return new EspelhoMensal.Identificacao(
                null, null, 7L, "Ana", "F1001", null, null, null, null, null, null);
    }

    private static EspelhoMensal.Marca marca(
            int hora, boolean incluida, boolean desconsiderada, String motivo) {
        return new EspelhoMensal.Marca(
                MES.atDay(3).atTime(hora, 0),
                TipoMarcacao.ENTRADA,
                incluida,
                desconsiderada,
                motivo);
    }

    private static String desenhado(EspelhoMensal e) throws IOException {
        try (PDDocument documento = Loader.loadPDF(new EspelhoPdf().desenhar(e))) {
            return new PDFTextStripper().getText(documento).replace("\r", "");
        }
    }

    @Test
    @DisplayName("CA-01: cabeçalho completo, totais e o aviso de que não é assinado")
    void cabecalho() throws IOException {
        var dia =
                new EspelhoMensal.Dia(
                        MES.atDay(3),
                        List.of(
                                marca(8, false, false, null),
                                marca(9, false, true, "Batida em dobro"),
                                marca(13, true, false, null)),
                        8.83,
                        8,
                        List.of("Feriado: Padroeira"));

        String texto = desenhado(espelho(completa(), List.of(dia), false));

        assertThat(texto)
                .contains(
                        "novembro de 2026",
                        "não é assinado digitalmente",
                        "Unidade Centro",
                        "11.222.333/0001-81",
                        "Ana de Teste",
                        "F1001",
                        "123.456.789-09",
                        "Analista",
                        "05/01/2026",
                        "38,5 h",
                        "Ciclo de 2 dias",
                        "08:00  Entrada",
                        "desconsiderada: Batida em dobro",
                        "(incluída)",
                        "Feriado: Padroeira",
                        "8h50",
                        "-1h30",
                        "Página 1 de 1")
                .doesNotContain("PARCIAL");
    }

    @Test
    @DisplayName("CA-01: o que o cadastro não tem sai como não informado; mês corrente é parcial")
    void semDados() throws IOException {
        String texto = desenhado(espelho(vazia(), List.of(), true));

        assertThat(texto)
                .contains("CPF: não informado", "Cargo: não informado", "PARCIAL")
                .contains("CNPJ/CPF: não informado");
    }

    @Test
    @DisplayName("CA-08: caractere fora da fonte vira ? e o motivo longo quebra em várias páginas")
    void caracteresEPaginas() throws IOException {
        String longo = "Motivo 😀 com quebra\nde linha e " + "x".repeat(300) + " fim";
        List<EspelhoMensal.Dia> dias = new ArrayList<>();
        for (int d = 1; d <= 30; d++) {
            dias.add(
                    new EspelhoMensal.Dia(
                            MES.atDay(d),
                            List.of(marca(8, false, true, longo), marca(9, false, true, longo)),
                            0,
                            8,
                            List.of()));
        }

        String texto = desenhado(espelho(completa(), dias, false));

        assertThat(texto).contains("Motivo ? com quebra de linha").doesNotContain("😀");
        assertThat(texto).contains("Página 2 de", "30/11");
    }
}
