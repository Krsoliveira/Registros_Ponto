package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.RecuperacaoSenhaPendenteDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.RecuperacaoSenhaServico;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A fila "Esqueci minha senha" do RH. Redefinir a senha segue em {@code /api/funcionarios}. */
@RestController
@RequestMapping("/api/recuperacao-senha")
public class RecuperacaoSenhaControlador {

    private final RecuperacaoSenhaServico recuperacao;

    public RecuperacaoSenhaControlador(RecuperacaoSenhaServico recuperacao) {
        this.recuperacao = recuperacao;
    }

    @GetMapping("/pendentes")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<RecuperacaoSenhaPendenteDTO>> pendentes(
            @AuthenticationPrincipal Usuario logado) {
        return ResponseEntity.ok(recuperacao.listarPendentes(logado));
    }

    /**
     * Descarta o pedido sem redefinir a senha. 404 se não existe, já foi encerrado ou não é seu.
     */
    @PostMapping("/{id}/dispensar")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<Void> dispensar(
            @PathVariable Long id, @AuthenticationPrincipal Usuario logado) {
        return recuperacao.dispensar(id, logado)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }
}
