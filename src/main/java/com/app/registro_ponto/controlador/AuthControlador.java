package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.LoginRequestDTO;
import com.app.registro_ponto.dto.LoginResponseDTO;
import com.app.registro_ponto.dto.TrocaDeSenhaDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.seguranca.ControleDeTentativas;
import com.app.registro_ponto.seguranca.JwtUtil;
import com.app.registro_ponto.servico.ContaServico;
import com.app.registro_ponto.servico.SenhaAtualIncorretaException;
import com.app.registro_ponto.servico.SessaoServico;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthControlador {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final ControleDeTentativas tentativas;
    private final ContaServico conta;
    private final SessaoServico sessoes;

    public AuthControlador(
            AuthenticationManager authenticationManager,
            JwtUtil jwtUtil,
            ControleDeTentativas tentativas,
            ContaServico conta,
            SessaoServico sessoes) {
        this.conta = conta;
        this.sessoes = sessoes;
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
            // Cada login abre uma sessão nova: a de outro aparelho deixa de valer.
            Usuario comSessaoNova = sessoes.iniciar((Usuario) auth.getPrincipal());
            return ResponseEntity.ok(respostaDeLogin(comSessaoNova));
        } catch (AuthenticationException e) {
            tentativas.registrarFalha(request.getLogin(), ip);
            EventosDeSeguranca.loginFalhou();
            // Senha errada, usuário inexistente, conta desativada ou bloqueada: a mesma resposta,
            // para não revelar se a conta existe nem em que estado está.
            return ResponseEntity.status(401).body("Login ou senha incorretos.");
        }
    }

    /**
     * Troca a senha de quem está logado (inclusive com senha provisória, a única chamada que ela
     * permite). A senha atual errada conta no limite de tentativas, como no login. Devolve um token
     * novo: os anteriores deixam de valer com a troca.
     */
    @PostMapping("/trocar-senha")
    public ResponseEntity<?> trocarSenha(
            @AuthenticationPrincipal Usuario logado,
            @RequestBody TrocaDeSenhaDTO dto,
            HttpServletRequest requisicao) {
        String ip = requisicao.getRemoteAddr();
        Duration espera = tentativas.bloqueadoPor(logado.getLogin(), ip);
        if (!espera.isZero()) {
            return respostaDeBloqueio(espera);
        }
        try {
            Usuario atualizado =
                    conta.trocarSenha(logado.getLogin(), dto.getSenhaAtual(), dto.getNovaSenha());
            tentativas.registrarSucesso(logado.getLogin(), ip);
            return ResponseEntity.ok(respostaDeLogin(sessoes.iniciar(atualizado)));
        } catch (SenhaAtualIncorretaException e) {
            tentativas.registrarFalha(logado.getLogin(), ip);
            // 400 e não 401: o front trata 401 como sessão expirada e deslogaria quem só errou a
            // senha.
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /**
     * Sair encerra a sessão no servidor: o token que ficou no navegador deixa de valer na hora. Sem
     * sessão válida não há o que encerrar e a resposta é a mesma.
     */
    @PostMapping("/sair")
    public ResponseEntity<Void> sair(@AuthenticationPrincipal Usuario logado) {
        if (logado != null) {
            sessoes.encerrar(logado);
        }
        return ResponseEntity.noContent().build();
    }

    private LoginResponseDTO respostaDeLogin(Usuario usuario) {
        LoginResponseDTO response = new LoginResponseDTO();
        response.setToken(jwtUtil.generateToken(usuario));
        response.setLogin(usuario.getLogin());
        response.setPerfil(usuario.getPerfil().name());
        response.setPrecisaTrocarSenha(usuario.isSenhaProvisoria());
        if (usuario.getFuncionario() != null) {
            response.setFuncionarioId(usuario.getFuncionario().getId());
            response.setNomeFuncionario(usuario.getFuncionario().getNome());
            response.setMatricula(usuario.getFuncionario().getMatricula());
        } else {
            response.setNomeFuncionario(usuario.getLogin());
        }
        return response;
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
