package com.app.registro_ponto.seguranca;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * Quem não está autenticado (sem token, token inválido, vencido, revogado pela troca de senha, de
 * usuário apagado ou de conta desativada) recebe 401, não 403. A tela trata o 401 voltando ao
 * login; o 403 fica só para quem está autenticado e não tem permissão (e para a senha provisória).
 * Sem isto, o Spring Security responde 403 e quem tinha a sessão vencida ficava num painel vazio.
 */
public class RespostaDeSessaoInvalida implements AuthenticationEntryPoint {

    static final String MENSAGEM = "Sessão expirada ou inválida. Entre novamente.";
    static final String MENSAGEM_SUBSTITUIDA =
            "Sua sessão foi encerrada porque você entrou em outro aparelho.";

    /** Atributo da requisição em que o filtro do token anota por que a sessão não vale. */
    public static final String ATRIBUTO_MOTIVO = "motivoDaSessaoInvalida";

    public static final String SESSAO_SUBSTITUIDA = "SESSAO_SUBSTITUIDA";
    public static final String SESSAO_INVALIDA = "SESSAO_INVALIDA";

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            AuthenticationException motivo)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "Bearer");
        boolean substituida = SESSAO_SUBSTITUIDA.equals(request.getAttribute(ATRIBUTO_MOTIVO));
        String corpo =
                "{\"codigo\":\"%s\",\"mensagem\":\"%s\"}"
                        .formatted(
                                substituida ? SESSAO_SUBSTITUIDA : SESSAO_INVALIDA,
                                substituida ? MENSAGEM_SUBSTITUIDA : MENSAGEM);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(corpo.getBytes(StandardCharsets.UTF_8));
    }
}
