package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.EstabelecimentoDTO;
import com.app.registro_ponto.dto.EstabelecimentoOpcaoDTO;
import com.app.registro_ponto.dto.VerificacaoCadeiaDTO;
import com.app.registro_ponto.servico.EstabelecimentoServico;
import com.app.registro_ponto.servico.VerificacaoCadeiaServico;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Dados do empregador: só o administrador cadastra e consulta. */
@RestController
@RequestMapping("/api/estabelecimentos")
public class EstabelecimentoControlador {

    private final EstabelecimentoServico servico;
    private final VerificacaoCadeiaServico verificacao;

    public EstabelecimentoControlador(
            EstabelecimentoServico servico, VerificacaoCadeiaServico verificacao) {
        this.servico = servico;
        this.verificacao = verificacao;
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<EstabelecimentoDTO> criar(@RequestBody EstabelecimentoDTO dto) {
        return ResponseEntity.ok(servico.criar(dto));
    }

    @GetMapping
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<List<EstabelecimentoDTO>> listar(
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + EstabelecimentoServico.TAMANHO_PADRAO_DA_PAGINA)
                    int tamanho) {
        return ResponseEntity.ok(servico.listar(pagina, tamanho));
    }

    /** Lista curta (id e nome) dos ativos, para quem cadastra funcionário escolher o vínculo. */
    @GetMapping("/opcoes")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<EstabelecimentoOpcaoDTO>> opcoes() {
        return ResponseEntity.ok(servico.listarOpcoes());
    }

    /** Confere a cadeia de marcações e aponta a primeira divergência (NSR, hash e contador). */
    @GetMapping("/{id}/verificacao-da-cadeia")
    @PreAuthorize("@permissaoServico.ehAdmin() or hasAuthority('ROLE_AUDITOR')")
    public ResponseEntity<VerificacaoCadeiaDTO> verificarCadeia(@PathVariable Long id) {
        return ResponseEntity.ok(verificacao.verificar(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<EstabelecimentoDTO> atualizar(
            @PathVariable Long id, @RequestBody EstabelecimentoDTO dto) {
        return ResponseEntity.ok(servico.atualizar(id, dto));
    }
}
