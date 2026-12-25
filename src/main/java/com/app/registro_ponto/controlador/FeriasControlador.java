package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.FeriasDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.FeriasServico;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ferias")
@PreAuthorize("hasAnyRole('ADMIN','RH') and @permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
public class FeriasControlador {
    private final FeriasServico ferias;

    public FeriasControlador(FeriasServico ferias) {
        this.ferias = ferias;
    }

    @GetMapping
    public List<FeriasDTO> listar(@RequestParam Long funcionarioId) {
        return ferias.historico(funcionarioId);
    }

    @GetMapping("/ocorrencias")
    public List<FeriasDTO.Ocorrencia> ocorrencias(@RequestParam Long funcionarioId) {
        return ferias.ocorrencias(funcionarioId);
    }

    @PostMapping
    public FeriasDTO criar(
            @AuthenticationPrincipal Usuario ator, @RequestBody FeriasDTO.Criar pedido) {
        return ferias.criar(ator, pedido);
    }

    @PostMapping("/{id}/cancelamento")
    public FeriasDTO cancelar(
            @AuthenticationPrincipal Usuario ator,
            @PathVariable Long id,
            @RequestBody FeriasDTO.Cancelar pedido) {
        return ferias.cancelar(ator, id, pedido);
    }
}
