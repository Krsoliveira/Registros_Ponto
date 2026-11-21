package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.EstabelecimentoDTO;
import com.app.registro_ponto.servico.EstabelecimentoServico;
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

    public EstabelecimentoControlador(EstabelecimentoServico servico) {
        this.servico = servico;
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

    @PutMapping("/{id}")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<EstabelecimentoDTO> atualizar(
            @PathVariable Long id, @RequestBody EstabelecimentoDTO dto) {
        return ResponseEntity.ok(servico.atualizar(id, dto));
    }
}
