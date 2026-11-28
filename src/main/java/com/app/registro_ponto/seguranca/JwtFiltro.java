package com.app.registro_ponto.seguranca;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtFiltro extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(JwtFiltro.class);

    private final JwtUtil jwtUtil;
    private final UserDetailsService userDetailsService;

    public JwtFiltro(JwtUtil jwtUtil, UserDetailsService userDetailsService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7);
        try {
            String username = jwtUtil.extractUsername(token);
            if (username != null
                    && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                if (jwtUtil.substituidaPorOutroLogin(token, userDetails)) {
                    request.setAttribute(
                            RespostaDeSessaoInvalida.ATRIBUTO_MOTIVO,
                            RespostaDeSessaoInvalida.SESSAO_SUBSTITUIDA);
                }
                if (jwtUtil.isTokenValid(token, userDetails) && contaDisponivel(userDetails)) {
                    if (exigeTrocaDeSenha(userDetails, request)) {
                        EventosDeSeguranca.senhaProvisoriaBarrouAcesso(
                                ((Usuario) userDetails).getId());
                        responderTrocaDeSenhaObrigatoria(response);
                        return;
                    }
                    UsernamePasswordAuthenticationToken authToken =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails, null, userDetails.getAuthorities());
                    authToken.setDetails(
                            new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException e) {
            // Token inválido, expirado ou de usuário removido: recusa prevista, a requisição segue
            // sem autenticação. Qualquer outro erro (ex.: banco fora) não é engolido: propaga.
            LOG.debug("Token recusado: {}", e.getClass().getSimpleName());
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Com senha provisória a API só aceita a troca da senha (e o login). O front leva o usuário à
     * tela de troca, mas a trava é aqui: o front nunca é a única barreira.
     */
    private static boolean exigeTrocaDeSenha(UserDetails userDetails, HttpServletRequest request) {
        if (!(userDetails instanceof Usuario usuario) || !usuario.isSenhaProvisoria()) {
            return false;
        }
        String caminho = request.getRequestURI();
        return caminho.startsWith("/api/")
                && !caminho.equals("/api/auth/trocar-senha")
                && !caminho.equals("/api/auth/login")
                && !caminho.equals("/api/auth/sair");
    }

    private static void responderTrocaDeSenhaObrigatoria(HttpServletResponse response)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter()
                .write(
                        "{\"codigo\":\"SENHA_PROVISORIA\","
                                + "\"mensagem\":\"Troque a senha provisória para continuar.\"}");
    }

    /** Token assinado e dentro do prazo não basta: a conta precisa estar ativa agora. */
    private static boolean contaDisponivel(UserDetails usuario) {
        boolean disponivel =
                usuario.isEnabled()
                        && usuario.isAccountNonLocked()
                        && usuario.isAccountNonExpired()
                        && usuario.isCredentialsNonExpired();
        if (!disponivel) {
            LOG.warn("Token recusado: conta desativada ou bloqueada.");
        }
        return disponivel;
    }
}
