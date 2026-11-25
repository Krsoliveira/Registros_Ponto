package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.CargoCadastroDTO;
import com.app.registro_ponto.dto.CargoDTO;
import com.app.registro_ponto.dto.GrupoCargoOpcaoDTO;
import com.app.registro_ponto.modelo.GrupoCargo;
import com.app.registro_ponto.servico.CargoServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Cargos (só o tipo). Quem gerencia funcionários lê a lista para escolher; criar, trocar o tipo,
 * ativar, desativar e excluir é só do administrador.
 */
@RestController
@RequestMapping("/api/cargos")
public class CargoControlador {

    private static final String SO_ADMIN = "hasRole('ADMIN')";

    private final CargoServico cargoServico;

    public CargoControlador(CargoServico cargoServico) {
        this.cargoServico = cargoServico;
    }

    @GetMapping("/grupos")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<GrupoCargoOpcaoDTO>> grupos() {
        return ResponseEntity.ok(cargoServico.listarGrupos());
    }

    @GetMapping
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<CargoDTO>> listar(
            @RequestParam(required = false) String grupo,
            @RequestParam(defaultValue = "false") boolean somenteAtivos,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        if (grupo != null && !grupo.isBlank()) {
            return PaginacaoDaApi.resposta(
                    cargoServico.listarPorGrupo(GrupoCargo.fromCodigo(grupo), pagina, tamanho));
        }
        return PaginacaoDaApi.resposta(cargoServico.listarTodos(somenteAtivos, pagina, tamanho));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<CargoDTO> buscar(@PathVariable Long id) {
        return ResponseEntity.ok(cargoServico.buscar(id));
    }

    @PostMapping
    @PreAuthorize(SO_ADMIN)
    public ResponseEntity<CargoDTO> cadastrar(@Valid @RequestBody CargoCadastroDTO dto) {
        return ResponseEntity.ok(cargoServico.cadastrar(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize(SO_ADMIN)
    public ResponseEntity<CargoDTO> atualizar(
            @PathVariable Long id, @Valid @RequestBody CargoCadastroDTO dto) {
        return ResponseEntity.ok(cargoServico.atualizar(id, dto));
    }

    @PatchMapping("/{id}/ativar")
    @PreAuthorize(SO_ADMIN)
    public ResponseEntity<CargoDTO> ativar(@PathVariable Long id) {
        return ResponseEntity.ok(cargoServico.definirAtivo(id, true));
    }

    @PatchMapping("/{id}/desativar")
    @PreAuthorize(SO_ADMIN)
    public ResponseEntity<CargoDTO> desativar(@PathVariable Long id) {
        return ResponseEntity.ok(cargoServico.definirAtivo(id, false));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(SO_ADMIN)
    public ResponseEntity<Void> excluir(@PathVariable Long id) {
        cargoServico.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
