package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.FuncionarioAtualizacaoDTO;
import com.app.registro_ponto.dto.FuncionarioDTO;
import com.app.registro_ponto.dto.FuncionarioResumoDTO;
import com.app.registro_ponto.dto.ResetSenhaDTO;
import com.app.registro_ponto.dto.VinculoEmLoteDTO;
import com.app.registro_ponto.servico.FuncionarioServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/funcionarios")
public class FuncionarioControlador {

    private final FuncionarioServico funcionarioServico;

    public FuncionarioControlador(FuncionarioServico funcionarioServico) {
        this.funcionarioServico = funcionarioServico;
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<FuncionarioResumoDTO> cadastrar(@RequestBody FuncionarioDTO dto) {
        return ResponseEntity.ok(funcionarioServico.cadastrar(dto));
    }

    @GetMapping
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<FuncionarioResumoDTO>> listarTodos(
            @RequestParam(required = false) Boolean ativo,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(funcionarioServico.listarTodos(ativo, pagina, tamanho));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<FuncionarioResumoDTO> buscar(@PathVariable Long id) {
        return ResponseEntity.ok(funcionarioServico.buscarPorId(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<FuncionarioResumoDTO> atualizar(
            @PathVariable Long id, @RequestBody FuncionarioAtualizacaoDTO dto) {
        return ResponseEntity.ok(funcionarioServico.atualizar(id, dto));
    }

    /** Vincula vários funcionários ao mesmo estabelecimento, tudo ou nada. */
    @PatchMapping("/estabelecimento")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<FuncionarioResumoDTO>> vincularEmLote(
            @RequestBody VinculoEmLoteDTO dto) {
        return ResponseEntity.ok(funcionarioServico.vincularEstabelecimentoEmLote(dto));
    }

    @PatchMapping("/{id}/desativar")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<FuncionarioResumoDTO> desativar(@PathVariable Long id) {
        return ResponseEntity.ok(funcionarioServico.desativar(id));
    }

    @PatchMapping("/{id}/ativar")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<FuncionarioResumoDTO> ativar(@PathVariable Long id) {
        return ResponseEntity.ok(funcionarioServico.ativar(id));
    }

    @PatchMapping("/{id}/senha")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<String> resetSenha(
            @PathVariable Long id, @Valid @RequestBody ResetSenhaDTO dto) {
        funcionarioServico.redefinirSenha(id, dto.getNovaSenha());
        return ResponseEntity.ok("Senha redefinida com sucesso.");
    }

    /** Senha aleatória, mostrada uma só vez. O texto não vai para o log. */
    @PostMapping("/{id}/senha-provisoria")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<Map<String, String>> gerarSenhaProvisoria(@PathVariable Long id) {
        return ResponseEntity.ok(
                Map.of("senhaProvisoria", funcionarioServico.gerarSenhaProvisoria(id)));
    }
}
