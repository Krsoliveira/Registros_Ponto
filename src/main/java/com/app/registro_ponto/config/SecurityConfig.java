package com.app.registro_ponto.config;

import com.app.registro_ponto.seguranca.JwtFiltro;
import com.app.registro_ponto.seguranca.RespostaDeSessaoInvalida;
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

    /**
     * Política de conteúdo (#102): tudo só do próprio domínio, sem 'unsafe-inline' em script nem em
     * estilo. Funciona porque o front não tem manipulador nem estilo inline e serve fontes, ícones
     * e Chart.js de {@code /vendor}. {@code style.display} e afins pelo JS (CSSOM) não são
     * bloqueados. O link para o OpenStreetMap é navegação, não carga de recurso, então não precisa
     * de liberação. Trusted Types limita o HTML confiável ao sanitizador local e a URL do service
     * worker à política {@code ponto-sw}.
     */
    private static final String POLITICA_DE_CONTEUDO =
            "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:;"
                    + " font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self';"
                    + " form-action 'self'; frame-ancestors 'none';"
                    + " require-trusted-types-for 'script'; trusted-types dompurify ponto-sw";

    private final JwtFiltro jwtFiltro;

    public SecurityConfig(JwtFiltro jwtFiltro) {
        this.jwtFiltro = jwtFiltro;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .headers(SecurityConfig::cabecalhosDeSeguranca)
                // Sem autenticação válida: 401 (a tela volta ao login). Sem permissão segue 403.
                .exceptionHandling(e -> e.authenticationEntryPoint(new RespostaDeSessaoInvalida()))
                .authorizeHttpRequests(auth ->
                        auth.requestMatchers("/api/auth/trocar-senha")
                                .authenticated()
                                .requestMatchers(
                                        "/api/auth/**",
                                        "/",
                                        "/index.html",
                                        "/dashboard.html",
                                        "/trocar-senha.html",
                                        "/esqueci-senha.html",
                                        "/css/**",
                                        "/js/**",
                                        "/vendor/**",
                                        "/img/**",
                                        "/icons/**",
                                        "/favicon.ico",
                                        "/favicon.svg",
                                        "/apple-touch-icon.png",
                                        "/manifest.webmanifest",
                                        "/sw.js")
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
     * o HSTS é do proxy, que é quem sabe se a borda confirmou HTTPS.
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
                .contentSecurityPolicy(c -> c.policyDirectives(POLITICA_DE_CONTEUDO));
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
