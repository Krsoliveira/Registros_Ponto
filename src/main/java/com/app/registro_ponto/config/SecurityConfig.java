package com.app.registro_ponto.config;

import com.app.registro_ponto.seguranca.JwtFiltro;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] PERFIS_COM_ESCRITA = {
        "ROLE_ADMIN", "ROLE_RH", "ROLE_FUNCIONARIO"
    };

    /** Geolocalização só para a própria página (é o que a marcação usa); o resto desligado. */
    private static final String PERMISSIONS_POLICY = "geolocation=(self), camera=(), microphone=()";

    private final JwtFiltro jwtFiltro;

    public SecurityConfig(JwtFiltro jwtFiltro) {
        this.jwtFiltro = jwtFiltro;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .headers(SecurityConfig::cabecalhosDeSeguranca)
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers("/api/auth/trocar-senha")
                                .authenticated()
                                .requestMatchers(
                                        "/api/auth/**",
                                        "/",
                                        "/index.html",
                                        "/dashboard.html",
                                        "/trocar-senha.html",
                                        "/css/**",
                                        "/js/**",
                                        "/favicon.ico")
                                .permitAll()
                                // Sondas do deploy: só o estado (UP/DOWN), sem detalhe; os demais
                                // endpoints
                                // do Actuator nem são expostos (ver management.endpoints).
                                .requestMatchers("/actuator/health", "/actuator/health/**")
                                .permitAll()
                                // O auditor é somente leitura: nenhuma escrita na API vale para ele
                                // (negado por padrão, vale para rotas futuras). Login e troca de
                                // senha já passaram nas regras acima.
                                .requestMatchers(HttpMethod.POST, "/api/**")
                                .hasAnyAuthority(PERFIS_COM_ESCRITA)
                                .requestMatchers(HttpMethod.PUT, "/api/**")
                                .hasAnyAuthority(PERFIS_COM_ESCRITA)
                                .requestMatchers(HttpMethod.PATCH, "/api/**")
                                .hasAnyAuthority(PERFIS_COM_ESCRITA)
                                .requestMatchers(HttpMethod.DELETE, "/api/**")
                                .hasAnyAuthority(PERFIS_COM_ESCRITA)
                                .anyRequest()
                                .authenticated())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwtFiltro, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Cabeçalhos de segurança da própria aplicação (#111): valem também sem o proxy (dev, testes) e
     * o proxy não os anula. O X-Content-Type-Options e o X-Frame-Options já vêm do Spring Security;
     * o HSTS é do proxy, que é quem sabe se a borda confirmou HTTPS. A CSP completa vem junto das
     * fontes e ícones locais (#102): por ora só impede que a página seja embutida em outra.
     */
    private static void cabecalhosDeSeguranca(HeadersConfigurer<HttpSecurity> cabecalhos) {
        cabecalhos
                .referrerPolicy(r ->
                        r.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy
                                        .STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .permissionsPolicyHeader(p -> p.policy(PERMISSIONS_POLICY))
                .crossOriginOpenerPolicy(c ->
                        c.policy(
                                CrossOriginOpenerPolicyHeaderWriter.CrossOriginOpenerPolicy
                                        .SAME_ORIGIN))
                .contentSecurityPolicy(c -> c.policyDirectives("frame-ancestors 'none'"));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
            throws Exception {
        return config.getAuthenticationManager();
    }
}
