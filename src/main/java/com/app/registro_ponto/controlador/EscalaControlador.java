package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.EscalaDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.EscalaServico;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Escalas do turno, por estabelecimento. Quem gerencia vê as de todos; os demais, só as do próprio
 * estabelecimento. Só quem tem o recurso de cadastro grava.
 */
@RestController
@RequestMapping("/api/escalas")
public class EscalaControlador {

    private final EscalaServico escalas;

    public EscalaControlador(EscalaServico escalas) {
        this.escalas = escalas;
    }

    @GetMapping
    public List<EscalaDTO> listar(
            @AuthenticationPrincipal Usuario ator,
            @RequestParam(required = false) Long estabelecimentoId) {
        return escalas.listarAtivas(ator, estabelecimentoId);
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public EscalaDTO criar(@AuthenticationPrincipal Usuario ator, @RequestBody EscalaDTO pedido) {
        return escalas.criar(ator, pedido);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public EscalaDTO atualizar(
            @AuthenticationPrincipal Usuario ator,
            @PathVariable Long id,
            @RequestBody EscalaDTO pedido) {
        return escalas.atualizar(ator, id, pedido);
    }

    @PatchMapping("/{id}/desativar")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<Void> desativar(
            @AuthenticationPrincipal Usuario ator, @PathVariable Long id) {
        escalas.desativar(ator, id);
        return ResponseEntity.noContent().build();
    }
}
