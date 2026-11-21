package com.app.registro_ponto.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.MalformedJwtException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class JwtFiltroTest {

    private static final String TOKEN = "token-de-teste";

    private JwtUtil jwtUtil;
    private UserDetailsService usuarios;
    private JwtFiltro filtro;
    private MockHttpServletRequest requisicao;
    private MockFilterChain cadeia;

    @BeforeEach
    void preparar() {
        jwtUtil = mock(JwtUtil.class);
        usuarios = mock(UserDetailsService.class);
        filtro = new JwtFiltro(jwtUtil, usuarios);
        requisicao = new MockHttpServletRequest("GET", "/api/ponto/registros");
        requisicao.addHeader("Authorization", "Bearer " + TOKEN);
        cadeia = new MockFilterChain();
    }

    @AfterEach
    void limpar() {
        SecurityContextHolder.clearContext();
    }

    private void filtrar() throws Exception {
        filtro.doFilter(requisicao, new MockHttpServletResponse(), cadeia);
    }

    private static UserDetails ativo() {
        return User.withUsername("maria").password("x").authorities(List.of()).build();
    }

    @Test
    @DisplayName("token válido autentica o usuário e segue a cadeia")
    void tokenValidoAutentica() throws Exception {
        UserDetails maria = ativo();
        when(jwtUtil.extractUsername(TOKEN)).thenReturn("maria");
        when(usuarios.loadUserByUsername("maria")).thenReturn(maria);
        when(jwtUtil.isTokenValid(TOKEN, maria)).thenReturn(true);

        filtrar();

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(cadeia.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("token malformado é recusado sem autenticar e a cadeia segue")
    void tokenMalformado() throws Exception {
        when(jwtUtil.extractUsername(TOKEN)).thenThrow(new MalformedJwtException("malformado"));

        filtrar();

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(cadeia.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("token de usuário que não existe mais é recusado sem autenticar")
    void usuarioInexistente() throws Exception {
        when(jwtUtil.extractUsername(TOKEN)).thenReturn("removido");
        when(usuarios.loadUserByUsername(anyString()))
                .thenThrow(new UsernameNotFoundException("removido"));

        filtrar();

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(cadeia.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("erro inesperado (ex.: banco fora) não é engolido")
    void erroInesperadoNaoEhEngolido() {
        when(jwtUtil.extractUsername(TOKEN)).thenReturn("maria");
        when(usuarios.loadUserByUsername("maria"))
                .thenThrow(new IllegalStateException("banco indisponível"));

        assertThatThrownBy(this::filtrar)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("banco indisponível");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
