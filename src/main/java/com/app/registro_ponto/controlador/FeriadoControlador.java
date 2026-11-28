package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.FeriadoCadastroDTO;
import com.app.registro_ponto.dto.FeriadoDTO;
import com.app.registro_ponto.servico.FeriadoServico;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Calendário de feriados por estabelecimento (#148): só o administrador consulta e altera. */
@RestController
@RequestMapping("/api/feriados")
public class FeriadoControlador {

    private final FeriadoServico servico;

    public FeriadoControlador(FeriadoServico servico) {
        this.servico = servico;
    }

    @GetMapping
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<List<FeriadoDTO>> listar(
            @RequestParam Long estabelecimentoId, @RequestParam int ano) {
        return ResponseEntity.ok(servico.listar(estabelecimentoId, ano));
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<FeriadoDTO> cadastrar(@RequestBody FeriadoCadastroDTO dto) {
        return ResponseEntity.ok(servico.cadastrar(dto));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<Void> remover(@PathVariable Long id) {
        servico.remover(id);
        return ResponseEntity.noContent().build();
    }
}
