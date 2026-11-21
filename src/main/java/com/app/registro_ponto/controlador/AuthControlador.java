package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.LoginRequestDTO;
import com.app.registro_ponto.dto.LoginResponseDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.seguranca.ControleDeTentativas;
import com.app.registro_ponto.seguranca.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthControlador {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final ControleDeTentativas tentativas;

    public AuthControlador(
            AuthenticationManager authenticationManager,
            JwtUtil jwtUtil,
            ControleDeTentativas tentativas) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.tentativas = tentativas;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody LoginRequestDTO request, HttpServletRequest requisicao) {
        // IP do socket: X-Forwarded-For é do cliente e não identifica ninguém.
        String ip = requisicao.getRemoteAddr();
        Duration espera = tentativas.bloqueadoPor(request.getLogin(), ip);
        if (!espera.isZero()) {
            return respostaDeBloqueio(espera);
        }
        try {
            Authentication auth =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    request.getLogin(), request.getSenha()));
            tentativas.registrarSucesso(request.getLogin(), ip);
            Usuario usuario = (Usuario) auth.getPrincipal();
            String token = jwtUtil.generateToken(usuario);

            LoginResponseDTO response = new LoginResponseDTO();
            response.setToken(token);
            response.setLogin(usuario.getLogin());
            response.setPerfil(usuario.getPerfil().name());

            if (usuario.getFuncionario() != null) {
                response.setFuncionarioId(usuario.getFuncionario().getId());
                response.setNomeFuncionario(usuario.getFuncionario().getNome());
                response.setMatricula(usuario.getFuncionario().getMatricula());
            } else {
                response.setNomeFuncionario(usuario.getLogin());
            }

            return ResponseEntity.ok(response);
        } catch (AuthenticationException e) {
            tentativas.registrarFalha(request.getLogin(), ip);
            // Senha errada, usuário inexistente, conta desativada ou bloqueada: a mesma resposta,
            // para não revelar se a conta existe nem em que estado está.
            return ResponseEntity.status(401).body("Login ou senha incorretos.");
        }
    }

    /** Mesma resposta para conta existente ou não: o limite não revela quem tem conta. */
    private static ResponseEntity<String> respostaDeBloqueio(Duration espera) {
        long segundos = Math.max(1, espera.toSeconds());
        long minutos = (segundos + 59) / 60;
        return ResponseEntity.status(429)
                .header("Retry-After", String.valueOf(segundos))
                .body(
                        "Muitas tentativas de login. Tente novamente em "
                                + minutos
                                + (minutos == 1 ? " minuto." : " minutos."));
    }
}
