package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.AtualizarPermissaoDTO;
import com.app.registro_ponto.dto.PermissaoRecursoDTO;
import com.app.registro_ponto.modelo.RecursoPermissao;
import com.app.registro_ponto.servico.PermissaoServico;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/permissoes")
public class PermissaoControlador {

    private final PermissaoServico permissaoServico;

    public PermissaoControlador(PermissaoServico permissaoServico) {
        this.permissaoServico = permissaoServico;
    }

    @GetMapping("/minhas")
    public ResponseEntity<Map<String, List<String>>> minhas() {
        return ResponseEntity.ok(Map.of("recursos", permissaoServico.recursosDoUsuarioAtual()));
    }

    @GetMapping("/recursos")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<List<Map<String, String>>> listarRecursos() {
        List<Map<String, String>> lista = Arrays.stream(RecursoPermissao.values())
                .map(r -> Map.of("codigo", r.name(), "label", r.getLabel()))
                .toList();
        return ResponseEntity.ok(lista);
    }

    @GetMapping("/recursos/{recurso}")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<PermissaoRecursoDTO> getRecurso(@PathVariable String recurso) {
        return ResponseEntity.ok(permissaoServico.getPermissaoRecurso(recurso));
    }

    @PutMapping("/recursos/{recurso}")
    @PreAuthorize("@permissaoServico.ehAdmin()")
    public ResponseEntity<PermissaoRecursoDTO> salvar(@PathVariable String recurso,
                                                       @RequestBody AtualizarPermissaoDTO dto) {
        return ResponseEntity.ok(permissaoServico.salvarPermissaoRecurso(recurso, dto));
    }
}
