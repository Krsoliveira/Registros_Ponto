package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.io.IOException;
import java.time.YearMonth;
import java.time.ZoneId;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletResponse;

/** A rota do espelho (#231): quem baixa o de quem, e o que sai no arquivo, no log e na resposta. */
@ExtendWith(OutputCaptureExtension.class)
class EspelhoApiTest extends IntegracaoBase {

    private final YearMonth mesAtual = YearMonth.now(ZoneId.of("America/Sao_Paulo"));

    private MockHttpServletResponse baixar(String token, String consulta) throws Exception {
        return consultar(token, "/api/espelho?" + consulta).andReturn().getResponse();
    }

    private String doMes(Usuario alvo) {
        return "mes=" + mesAtual + "&matricula=" + alvo.getFuncionario().getMatricula();
    }

    @Test
    @DisplayName("CA-07: o funcionário baixa o próprio PDF, sem cache, sem coordenada nem local")
    void proprio() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacao(u.getFuncionario(), est, "ENTRADA");
        String token = entrar(u);

        for (String consulta : new String[] {"mes=" + mesAtual, doMes(u)}) {
            MockHttpServletResponse r = baixar(token, consulta);

            assertThat(r.getStatus()).isEqualTo(200);
            assertThat(r.getContentType()).isEqualTo("application/pdf");
            assertThat(r.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(r.getHeader("Content-Disposition"))
                    .contains(
                            "attachment",
                            "espelho-%s-%s.pdf"
                                    .formatted(u.getFuncionario().getMatricula(), mesAtual));
            assertThat(texto(r)).contains(u.getFuncionario().getNome(), "Entrada");
        }
    }

    @Test
    @DisplayName("CA-06: ninguém sem a permissão baixa o de outro, exista a matrícula ou não")
    void deOutraPessoa() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String funcionario = entrar(criarUsuario(Perfil.FUNCIONARIO));
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        assertThat(baixar(funcionario, doMes(alvo)).getStatus()).isEqualTo(403);
        assertThat(baixar(funcionario, "mes=" + mesAtual + "&matricula=NAO-EXISTE").getStatus())
                .isEqualTo(403);
        assertThat(baixar(auditor, "mes=" + mesAtual).getStatus()).isEqualTo(400);
        assertThat(baixar(null, doMes(alvo)).getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("o auditor baixa o espelho da matrícula informada, e a emissão fica no log")
    void auditor(CapturedOutput saida) throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        String auditor = entrar(criarUsuario(Perfil.AUDITOR));

        MockHttpServletResponse r = baixar(auditor, doMes(alvo));

        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getContentType()).isEqualTo("application/pdf");
        assertThat(texto(r))
                .contains(alvo.getFuncionario().getNome(), "não é assinado digitalmente");
        assertThat(baixar(auditor, "mes=" + mesAtual + "&matricula=NAO-EXISTE").getStatus())
                .isEqualTo(400);
        assertThat(saida.getAll())
                .contains("ESPELHO_EMITIDO")
                .doesNotContain(alvo.getFuncionario().getCpf(), alvo.getFuncionario().getNome());
    }

    @Test
    @DisplayName("CA-06: quem tem a permissão de cadastro baixa o de qualquer um")
    void comPermissao() throws Exception {
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO);
        for (Perfil perfil : new Perfil[] {Perfil.ADMIN, Perfil.RH}) {
            String token = entrar(criarUsuario(perfil));

            assertThat(baixar(token, doMes(alvo)).getStatus()).isEqualTo(200);
            assertThat(baixar(token, "mes=" + mesAtual + "&matricula=NAO-EXISTE").getStatus())
                    .isEqualTo(400);
        }
    }

    @Test
    @DisplayName("CA-05: mês ausente, mal formado ou futuro dá 400")
    void mesInvalido() throws Exception {
        String token = entrar(criarUsuario(Perfil.FUNCIONARIO));

        for (String consulta :
                new String[] {
                    "",
                    "mes=",
                    "mes=2026-13",
                    "mes=12-2026",
                    "mes=1999-01",
                    "mes=" + mesAtual.plusMonths(1)
                }) {
            assertThat(baixar(token, consulta).getStatus()).as(consulta).isEqualTo(400);
        }
    }

    @Test
    @DisplayName("CA-09: a emissão vai para o log só com ids e mês")
    void log(CapturedOutput saida) throws Exception {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        String token = entrar(u);

        baixar(token, "mes=" + mesAtual);

        assertThat(saida.getAll())
                .contains("ESPELHO_EMITIDO")
                .doesNotContain(u.getFuncionario().getCpf(), u.getFuncionario().getNome());
    }

    private static String texto(MockHttpServletResponse r) throws IOException {
        try (PDDocument documento = Loader.loadPDF(r.getContentAsByteArray())) {
            return new PDFTextStripper().getText(documento);
        }
    }
}
