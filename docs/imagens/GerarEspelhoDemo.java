import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.servico.EspelhoPdf;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

// Execute com as classes compiladas da aplicação e as dependências do PDFBox no classpath.
class GerarEspelhoDemo {
    public static void main(String[] args) throws Exception {
        var id = new EspelhoMensal.Identificacao(
                "Unidade de demonstração", null, 1L, "Pessoa Exemplo", "DEMO01", null, "Analista",
                LocalDate.of(2026, 1, 5), "Comercial", new BigDecimal("40"), null);
        var dias = new ArrayList<EspelhoMensal.Dia>();
        for (int dia = 9; dia <= 13; dia++) {
            var data = LocalDate.of(2026, 11, dia);
            var marcas = List.of(
                    new EspelhoMensal.Marca(data.atTime(8, 0), TipoMarcacao.ENTRADA, false, false, null),
                    new EspelhoMensal.Marca(data.atTime(12, 0), TipoMarcacao.SAIDA_INTERVALO, false, false, null),
                    new EspelhoMensal.Marca(data.atTime(13, 0), TipoMarcacao.RETORNO_INTERVALO, false, false, null),
                    new EspelhoMensal.Marca(data.atTime(17, 0), TipoMarcacao.SAIDA_FINAL, false, false, null));
            dias.add(new EspelhoMensal.Dia(data, marcas, 8, 8, List.of()));
        }
        var espelho = new EspelhoMensal(id, YearMonth.of(2026, 11),
                LocalDate.of(2026, 11, 13).atTime(18, 0), true, dias,
                new EspelhoMensal.Totais(40, 40, 0, 0, 0));
        Files.write(Path.of("docs/imagens/espelho-demo.pdf"), new EspelhoPdf().desenhar(espelho));
    }
}
