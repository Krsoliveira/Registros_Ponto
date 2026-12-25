package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.ContaDeAcessoDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.ContaDeAcessoServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** As contas de acesso sem funcionário: só o administrador vê e altera. */
@RestController
@RequestMapping("/api/contas")
@PreAuthorize("@permissaoServico.ehAdmin()")
public class ContaDeAcessoControlador {

    private final ContaDeAcessoServico contas;

    public ContaDeAcessoControlador(ContaDeAcessoServico contas) {
        this.contas = contas;
    }

    @GetMapping
    public ResponseEntity<List<ContaDeAcessoDTO>> listar(
            @AuthenticationPrincipal Usuario logado,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(contas.listar(logado, pagina, tamanho));
    }

    @PatchMapping("/{id}/desativar")
    public ResponseEntity<ContaDeAcessoDTO> desativar(
            @PathVariable Long id, @AuthenticationPrincipal Usuario logado) {
        return ResponseEntity.ok(contas.desativar(id, logado));
    }

    @PatchMapping("/{id}/ativar")
    public ResponseEntity<ContaDeAcessoDTO> ativar(
            @PathVariable Long id, @AuthenticationPrincipal Usuario logado) {
        return ResponseEntity.ok(contas.ativar(id, logado));
    }

    @PostMapping("/{id}/senha-provisoria")
    public ResponseEntity<Map<String, String>> gerarSenhaProvisoria(
            @PathVariable Long id, @AuthenticationPrincipal Usuario logado) {
        return ResponseEntity.ok(
                Map.of("senhaProvisoria", contas.gerarSenhaProvisoria(id, logado)));
    }
}
