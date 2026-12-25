package com.app.registro_ponto.config;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.servico.CargoEmConflitoException;
import com.app.registro_ponto.servico.UltimoAdministradorException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<String> handleValidation(MethodArgumentNotValidException e) {
        FieldError fe = e.getBindingResult().getFieldError();
        String msg =
                fe != null && fe.getDefaultMessage() != null
                        ? fe.getDefaultMessage()
                        : "Dados inválidos.";
        return ResponseEntity.badRequest().body(msg);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleIllegalArgument(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }

    /** Corpo ilegível (JSON quebrado, horário "25:00"): erro de quem chama, sem eco do valor. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<String> handleCorpoIlegivel(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body("Corpo da requisição inválido.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<String> handleParametroInvalido(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.badRequest().body("Parâmetro da requisição inválido.");
    }

    /** Parâmetro obrigatório ausente: erro de quem chama, não falha do servidor. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<String> handleParametroAusente(
            MissingServletRequestParameterException e) {
        return ResponseEntity.badRequest().body("Parâmetro da requisição ausente.");
    }

    @ExceptionHandler(CargoEmConflitoException.class)
    public ResponseEntity<String> handleCargoEmConflito(CargoEmConflitoException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
    }

    @ExceptionHandler(UltimoAdministradorException.class)
    public ResponseEntity<String> handleUltimoAdministrador(UltimoAdministradorException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
    }

    /**
     * Outra operação sobre o mesmo funcionário segura a linha dele (marcação, inclusão, declaração,
     * tratamento). Não é falha do sistema: tenta-se de novo em instantes.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<String> handleBloqueioOcupado(PessimisticLockingFailureException e) {
        LOG.warn("Bloqueio da linha do funcionário ocupado: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body("Há outra operação em andamento neste cadastro. Tente de novo em instantes.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<String> handleAccessDenied(AccessDeniedException e) {
        EventosDeSeguranca.acessoNegado(usuarioAtual());
        return ResponseEntity.status(403).body("Acesso negado.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<String> handleMetodoNaoPermitido(
            HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body("Método não permitido.");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<String> handleRotaInexistente(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Recurso não encontrado.");
    }

    private static Long usuarioAtual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Usuario usuario
                ? usuario.getId()
                : null;
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleGeneric(Exception e) {
        // Erro de sistema: o detalhe fica no log para reproduzir; o cliente recebe só o genérico.
        LOG.error("Erro inesperado ao processar a requisição", e);
        return ResponseEntity.internalServerError().body("Erro interno do servidor.");
    }
}
