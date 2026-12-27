package com.app.registro_ponto.controlador;

import com.app.registro_ponto.config.CorpoEstrito;
import com.app.registro_ponto.dto.MarcacaoParaTratarDTO;
import com.app.registro_ponto.dto.TratamentoRequestDTO;
import com.app.registro_ponto.dto.TratamentoResultadoDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import com.app.registro_ponto.servico.TratamentoDeMarcacaoServico;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** Tratamento de marcações pelo RH (ADR-0010). Só cria: não há rota para alterar nem desfazer. */
@RestController
@RequestMapping("/api/ponto/tratamentos")
public class TratamentoDeMarcacaoControlador {

    private final TratamentoDeMarcacaoServico tratamentos;

    public TratamentoDeMarcacaoControlador(TratamentoDeMarcacaoServico tratamentos) {
        this.tratamentos = tratamentos;
    }

    /** As marcações dos últimos 30 dias de outro funcionário, para escolher o que tratar. */
    @GetMapping("/marcacoes")
    @PreAuthorize("@permissaoServico.temRecurso('TRATAR_MARCACAO')")
    public ResponseEntity<List<MarcacaoParaTratarDTO>> marcacoes(
            @AuthenticationPrincipal Usuario usuario,
            @RequestParam String matricula,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamanho) {
        return PaginacaoDaApi.resposta(
                tratamentos.marcacoesParaTratar(usuario, matricula, pagina, tamanho));
    }

    @PostMapping
    @PreAuthorize("@permissaoServico.temRecurso('TRATAR_MARCACAO')")
    public ResponseEntity<TratamentoResultadoDTO> tratar(
            @AuthenticationPrincipal Usuario usuario, @RequestBody JsonNode corpo) {
        // Leitura rígida: o nome de campo errado não pode virar outro pedido (#205).
        TratamentoRequestDTO pedido = CorpoEstrito.ler(corpo, TratamentoRequestDTO.class);
        return ResponseEntity.ok(tratamentos.tratar(usuario, pedido));
    }
}
