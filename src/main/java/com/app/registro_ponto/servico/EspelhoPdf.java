package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.dominio.PadraoDeJornada;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.springframework.stereotype.Component;

/**
 * Desenha o espelho do mês em PDF (A4). É a única classe que conhece a biblioteca (ADR-0014). O que
 * a fonte padrão do PDF não representa sai como {@code ?}.
 */
@Component
public class EspelhoPdf {

    private static final String NAO_INFORMADO = "não informado";
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_E_HORA =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM EEE", PT_BR);
    private static final DateTimeFormatter MES =
            DateTimeFormatter.ofPattern("MMMM 'de' yyyy", PT_BR);

    public byte[] desenhar(EspelhoMensal espelho) {
        try (PDDocument documento = new PDDocument();
                ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            // Sem nome nem CPF nos metadados: eles aparecem em listas de arquivos.
            documento.getDocumentInformation().setTitle("Espelho de ponto " + espelho.mes());
            try (Folha folha = new Folha(documento)) {
                cabecalho(folha, espelho);
                tabela(folha, espelho.dias());
                totais(folha, espelho.totais());
            }
            numerarPaginas(documento);
            documento.save(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao gerar o PDF do espelho.", e);
        }
    }

    private static void cabecalho(Folha folha, EspelhoMensal e) throws IOException {
        EspelhoMensal.Identificacao id = e.identificacao();
        folha.paragrafo(folha.negrito, 15, "Espelho de ponto - " + e.mes().format(MES));
        if (e.parcial()) {
            folha.paragrafo(
                    folha.negrito,
                    9,
                    "PARCIAL: mês em andamento, calculado até " + e.emissao().format(DATA_E_HORA));
        }
        folha.paragrafo(
                folha.normal,
                9,
                "Emitido em "
                        + e.emissao().format(DATA_E_HORA)
                        + ". Este documento não é assinado digitalmente.");
        folha.pular(6);
        folha.paragrafo(folha.negrito, 10, "Empregador");
        folha.paragrafo(
                folha.normal,
                9,
                texto(id.empregadorNome())
                        + "   CNPJ/CPF: "
                        + documentoFormatado(id.empregadorDocumento()));
        folha.pular(4);
        folha.paragrafo(folha.negrito, 10, "Trabalhador");
        folha.paragrafo(
                folha.normal, 9, texto(id.nome()) + "   Matrícula: " + texto(id.matricula()));
        folha.paragrafo(
                folha.normal,
                9,
                "CPF: "
                        + documentoFormatado(id.cpf())
                        + "   Cargo: "
                        + texto(id.cargo())
                        + "   Primeiro dia de trabalho: "
                        + (id.primeiroDiaDeTrabalho() == null
                                ? NAO_INFORMADO
                                : id.primeiroDiaDeTrabalho().format(DATA)));
        folha.pular(4);
        folha.paragrafo(folha.negrito, 10, "Jornada contratual");
        folha.paragrafo(
                folha.normal,
                9,
                "Turno: " + texto(id.turno()) + "   Carga semanal: " + carga(id.cargaSemanal()));
        if (id.padrao() != null) {
            folha.paragrafo(folha.normal, 9, padrao(id.padrao()));
        }
        folha.pular(8);
    }

    private static void tabela(Folha folha, List<EspelhoMensal.Dia> dias) throws IOException {
        folha.titulosDaTabela();
        for (EspelhoMensal.Dia dia : dias) {
            List<String> linhas = new ArrayList<>();
            dia.marcas().forEach(m -> linhas.addAll(folha.quebrarNaColuna(marca(m))));
            dia.avisos().forEach(a -> linhas.addAll(folha.quebrarNaColuna("* " + a)));
            folha.linhaDoDia(
                    dia.data().format(DIA), linhas, horas(dia.trabalhado()), horas(dia.esperado()));
        }
    }

    private static void totais(Folha folha, EspelhoMensal.Totais t) throws IOException {
        folha.pular(8);
        folha.garantir(80);
        folha.paragrafo(folha.negrito, 10, "Totais do mês");
        folha.paragrafo(
                folha.normal,
                9,
                "Trabalhado: " + horas(t.trabalhado()) + "   Esperado: " + horas(t.esperado()));
        folha.paragrafo(
                folha.normal,
                9,
                "Diferença: " + horas(t.diferenca()) + "   Compensado: " + horas(t.compensado()));
        folha.paragrafo(
                folha.negrito,
                9,
                "Saldo do banco de horas ao fim do período: " + horas(t.saldoAcumulado()));
    }

    private static String marca(EspelhoMensal.Marca m) {
        String base = m.hora().format(HORA) + "  " + m.tipo().getLabel();
        if (m.desconsiderada()) {
            String origem = m.incluida() ? "incluída e desconsiderada" : "desconsiderada";
            return base + " (" + origem + ": " + texto(m.motivo()) + ")";
        }
        return m.incluida() ? base + " (incluída)" : base;
    }

    /** 8.83 vira "8h50"; o sinal fica na frente. */
    private static String horas(double valor) {
        long minutos = Math.round(Math.abs(valor) * 60);
        String sinal = valor < 0 && minutos > 0 ? "-" : "";
        return "%s%dh%02d".formatted(sinal, minutos / 60, minutos % 60);
    }

    private static String carga(BigDecimal carga) {
        return carga == null
                ? NAO_INFORMADO
                : carga.stripTrailingZeros().toPlainString().replace('.', ',') + " h";
    }

    private static String padrao(PadraoDeJornada padrao) {
        String dias =
                padrao.minutosPorDia().stream()
                        .map(m -> horas(m / 60.0))
                        .collect(Collectors.joining(", "));
        return "Ciclo de "
                + padrao.minutosPorDia().size()
                + " dias a partir de "
                + padrao.referencia().format(DATA)
                + ": "
                + dias
                + (padrao.feriadoAbate() ? ". Feriado abate." : ". Feriado não abate.");
    }

    private static String documentoFormatado(String documento) {
        if (documento == null) {
            return NAO_INFORMADO;
        }
        if (documento.length() == 11) {
            return documento.replaceFirst("(.{3})(.{3})(.{3})(.{2})", "$1.$2.$3-$4");
        }
        return documento.length() == 14
                ? documento.replaceFirst("(.{2})(.{3})(.{3})(.{4})(.{2})", "$1.$2.$3/$4-$5")
                : documento;
    }

    private static String texto(String valor) {
        return valor == null || valor.isBlank() ? NAO_INFORMADO : valor;
    }

    private static void numerarPaginas(PDDocument documento) throws IOException {
        PDFont fonte = new PDType1Font(FontName.HELVETICA);
        int total = documento.getNumberOfPages();
        for (int i = 0; i < total; i++) {
            try (PDPageContentStream conteudo =
                    new PDPageContentStream(
                            documento,
                            documento.getPage(i),
                            PDPageContentStream.AppendMode.APPEND,
                            true)) {
                conteudo.beginText();
                conteudo.setFont(fonte, 8);
                conteudo.newLineAtOffset(Folha.DIREITA - 60, 24);
                conteudo.showText("Página " + (i + 1) + " de " + total);
                conteudo.endText();
            }
        }
    }

    /** A página corrente e a altura em que se escreve; abre outra quando acaba o espaço. */
    private static final class Folha implements AutoCloseable {

        static final float DIREITA = PDRectangle.A4.getWidth() - 36;
        private static final float ESQUERDA = 36;
        private static final float TOPO = PDRectangle.A4.getHeight() - 40;
        private static final float RODAPE = 44;
        private static final float COLUNA_MARCACOES = ESQUERDA + 66;
        private static final float COLUNA_TRABALHADO = DIREITA - 108;
        private static final float COLUNA_ESPERADO = DIREITA - 48;
        private static final float ENTRELINHA = 11;

        final PDFont normal = new PDType1Font(FontName.HELVETICA);
        final PDFont negrito = new PDType1Font(FontName.HELVETICA_BOLD);
        private final PDDocument documento;
        private PDPageContentStream conteudo;
        private float y;

        Folha(PDDocument documento) throws IOException {
            this.documento = documento;
            novaPagina();
        }

        private void novaPagina() throws IOException {
            if (conteudo != null) {
                conteudo.close();
            }
            PDPage pagina = new PDPage(PDRectangle.A4);
            documento.addPage(pagina);
            conteudo = new PDPageContentStream(documento, pagina);
            y = TOPO;
        }

        /** Abre outra página se não couber a altura pedida. */
        void garantir(float altura) throws IOException {
            if (y - altura < RODAPE) {
                novaPagina();
            }
        }

        void pular(float altura) {
            y -= altura;
        }

        void paragrafo(PDFont fonte, float tamanho, String texto) throws IOException {
            for (String linha : quebrar(fonte, tamanho, texto, DIREITA - ESQUERDA)) {
                garantir(tamanho + 4);
                escrever(fonte, tamanho, ESQUERDA, linha);
                y -= tamanho + 4;
            }
        }

        void titulosDaTabela() throws IOException {
            garantir(ENTRELINHA * 3);
            escrever(negrito, 8, ESQUERDA, "Data");
            escrever(negrito, 8, COLUNA_MARCACOES, "Marcações");
            escrever(negrito, 8, COLUNA_TRABALHADO, "Trabalhado");
            escrever(negrito, 8, COLUNA_ESPERADO, "Esperado");
            y -= 4;
            traco();
            y -= ENTRELINHA;
        }

        /** Escreve o dia; se as marcações não couberem, continua na página seguinte. */
        void linhaDoDia(String data, List<String> linhas, String trabalhado, String esperado)
                throws IOException {
            garantirNaTabela();
            escrever(normal, 8, ESQUERDA, data);
            escrever(normal, 8, COLUNA_TRABALHADO, trabalhado);
            escrever(normal, 8, COLUNA_ESPERADO, esperado);
            for (int i = 0; i < Math.max(1, linhas.size()); i++) {
                if (i > 0) {
                    y -= ENTRELINHA;
                    garantirNaTabela();
                }
                escrever(normal, 8, COLUNA_MARCACOES, linhas.isEmpty() ? "-" : linhas.get(i));
            }
            y -= 4;
            traco();
            y -= ENTRELINHA;
        }

        private void garantirNaTabela() throws IOException {
            if (y - ENTRELINHA < RODAPE) {
                novaPagina();
                titulosDaTabela();
            }
        }

        List<String> quebrarNaColuna(String texto) {
            return quebrar(normal, 8, texto, COLUNA_TRABALHADO - COLUNA_MARCACOES - 8);
        }

        /** Quebra por palavras; uma palavra maior que a largura é cortada. */
        private static List<String> quebrar(
                PDFont fonte, float tamanho, String texto, float largura) {
            List<String> linhas = new ArrayList<>();
            StringBuilder atual = new StringBuilder();
            for (String palavra : representavel(fonte, texto).split(" ")) {
                String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
                if (largura(fonte, tamanho, tentativa) <= largura) {
                    atual.setLength(0);
                    atual.append(tentativa);
                    continue;
                }
                if (!atual.isEmpty()) {
                    linhas.add(atual.toString());
                    atual.setLength(0);
                }
                for (char c : palavra.toCharArray()) {
                    if (largura(fonte, tamanho, atual.toString() + c) > largura) {
                        linhas.add(atual.toString());
                        atual.setLength(0);
                    }
                    atual.append(c);
                }
            }
            linhas.add(atual.toString());
            return linhas;
        }

        private static float largura(PDFont fonte, float tamanho, String texto) {
            try {
                return fonte.getStringWidth(texto) / 1000 * tamanho;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** Troca o que a fonte não tem por "?" e quebras de linha e tabulações por espaço. */
        private static String representavel(PDFont fonte, String texto) {
            StringBuilder limpo = new StringBuilder();
            texto.codePoints().forEach(codigo -> limpo.append(caractere(fonte, codigo)));
            return limpo.toString();
        }

        private static String caractere(PDFont fonte, int codigo) {
            if (Character.isWhitespace(codigo) || Character.isISOControl(codigo)) {
                return " ";
            }
            String caractere = Character.toString(codigo);
            try {
                fonte.encode(caractere);
                return caractere;
            } catch (IOException | IllegalArgumentException e) {
                return "?";
            }
        }

        private void escrever(PDFont fonte, float tamanho, float x, String texto)
                throws IOException {
            conteudo.beginText();
            conteudo.setFont(fonte, tamanho);
            conteudo.newLineAtOffset(x, y);
            conteudo.showText(representavel(fonte, texto));
            conteudo.endText();
        }

        private void traco() throws IOException {
            conteudo.setLineWidth(0.3f);
            conteudo.moveTo(ESQUERDA, y);
            conteudo.lineTo(DIREITA, y);
            conteudo.stroke();
        }

        @Override
        public void close() throws IOException {
            conteudo.close();
        }
    }
}
