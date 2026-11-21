package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.CargoCadastroDTO;
import com.app.registro_ponto.dto.GrupoCargoOpcaoDTO;
import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.GrupoCargo;
import com.app.registro_ponto.servico.CargoServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cargos")
public class CargoControlador {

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
    public ResponseEntity<List<Cargo>> listar(
            @RequestParam(required = false) String grupo,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        if (grupo != null && !grupo.isBlank()) {
            return PaginacaoDaApi.resposta(
                    cargoServico.listarPorGrupo(GrupoCargo.fromCodigo(grupo), pagina, tamanho));
        }
        return PaginacaoDaApi.resposta(cargoServico.listarTodos(pagina, tamanho));
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<Cargo> cadastrar(@Valid @RequestBody CargoCadastroDTO dto) {
        return ResponseEntity.ok(cargoServico.cadastrar(dto));
    }
}
