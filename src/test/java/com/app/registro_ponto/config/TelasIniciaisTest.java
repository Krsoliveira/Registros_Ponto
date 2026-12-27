package com.app.registro_ponto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** #106: o que resta nas telas de login, troca de senha e auditoria. */
class TelasIniciaisTest {

    private static String ler(String caminho) throws IOException {
        return new ClassPathResource(caminho).getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("o bloqueio informa o tempo de espera na mensagem")
    void bloqueioComPrazo() throws IOException {
        String script = ler("static/js/bloqueio-ui.js");
        assertThat(script).contains("Aguarde ${prazo} e tente de novo.");
    }

    @Test
    @DisplayName("a troca de senha mostra a política, a força e o aviso de sessão")
    void trocaDeSenha() throws IOException {
        String html = ler("static/trocar-senha.html");
        assertThat(html)
                .contains(
                        "ao menos 10 caracteres",
                        "login e da matrícula",
                        "senhas comuns",
                        "id=\"forcaSenha\"",
                        "outras sessões desta conta são encerradas",
                        "id=\"trocaMsg\"",
                        "tabindex=\"-1\"");
        String script = ler("static/js/trocar-senha.js");
        assertThat(script).contains("atualizarForca()", "msg.focus()", "tamanho < 10");
    }

    @Test
    @DisplayName("a auditoria avisa que a coordenada é indício e o menu recebe foco")
    void auditoria() throws IOException {
        String html = ler("static/dashboard.html");
        assertThat(html)
                .contains(
                        "<h1 class=\"page-title\" id=\"pageTitle\">",
                        "indício para conferir a jornada, não uma prova",
                        "href=\"#\"",
                        "id=\"formEspelhoAuditoria\"",
                        "Baixar espelho (PDF)");
        String script = ler("static/js/dashboard.js");
        assertThat(script).contains("avisoDaCoordenada(", "evento.preventDefault()");
        assertThat(ler("static/js/espelho.js")).contains("baixarEspelhoDoAuditor");
    }
}
