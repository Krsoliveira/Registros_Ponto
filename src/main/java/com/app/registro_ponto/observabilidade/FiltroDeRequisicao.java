package com.app.registro_ponto.observabilidade;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Dá a cada requisição um identificador próprio, presente em todo log escrito durante ela e
 * devolvido em {@code X-Request-Id}: quem reporta um erro informa o id e o log certo aparece.
 *
 * <p>Roda antes de toda a cadeia de segurança, para que até as respostas recusadas (401, 403, 429)
 * carreguem o id. O id é sempre gerado aqui: um valor vindo do cliente permitiria forjar linhas de
 * log ou colidir com o de outra requisição.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FiltroDeRequisicao extends OncePerRequestFilter {

    public static final String CABECALHO = "X-Request-Id";
    public static final String CHAVE_MDC = "requestId";

    private static final String PREFIXO_API = "/api/";
    private static final Logger LOG = LoggerFactory.getLogger(FiltroDeRequisicao.class);

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String id = UUID.randomUUID().toString();
        MDC.put(CHAVE_MDC, id);
        response.setHeader(CABECALHO, id);
        long inicio = System.nanoTime();
        // Se a cadeia lançar, o container responde 500: é o que o registro de acesso deve mostrar.
        int status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        try {
            filterChain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            registrarAcesso(request, status, inicio);
            MDC.remove(CHAVE_MDC);
        }
    }

    /**
     * Uma linha por chamada à API, só com método, caminho (sem a query, que pode ter filtro com
     * dado pessoal), status e duração. Estáticos e sondas de saúde não entram: seriam só ruído.
     */
    private static void registrarAcesso(HttpServletRequest request, int status, long inicioNanos) {
        if (!request.getRequestURI().startsWith(PREFIXO_API)) {
            return;
        }
        long duracaoMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNanos);
        LOG.atInfo()
                .addKeyValue("metodo", request.getMethod())
                .addKeyValue("caminho", request.getRequestURI())
                .addKeyValue("status", status)
                .addKeyValue("duracaoMs", duracaoMs)
                .log(
                        "requisicao {} {} -> {} ({} ms)",
                        request.getMethod(),
                        request.getRequestURI(),
                        status,
                        duracaoMs);
    }
}
