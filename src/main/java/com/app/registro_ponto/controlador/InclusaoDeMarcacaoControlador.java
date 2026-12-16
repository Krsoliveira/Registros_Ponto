package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.DeclaracaoDePeriodoDTO;
import com.app.registro_ponto.dto.InclusaoDeMarcacaoRequestDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.dto.ResultadoDeclaracaoPeriodoDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.InclusaoDeMarcacaoServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inclusão de marcação esquecida (passo de teste, desligado por padrão). Só existe criar e listar:
 * não há rota para alterar nem apagar, e o banco recusa as duas.
 */
@RestController
@RequestMapping("/api/ponto/inclusoes")
public class InclusaoDeMarcacaoControlador {

    private final InclusaoDeMarcacaoServico inclusoes;

    public InclusaoDeMarcacaoControlador(InclusaoDeMarcacaoServico inclusoes) {
        this.inclusoes = inclusoes;
    }

    /** O próprio funcionário inclui o que esqueceu, com justificativa; vale só para ele. */
    @PostMapping
    public ResponseEntity<List<RegistroPontoDTO>> incluir(
            @AuthenticationPrincipal Usuario usuario,
            @RequestBody InclusaoDeMarcacaoRequestDTO pedido) {
        return ResponseEntity.ok(inclusoes.incluir(usuario, pedido));
    }

    /**
     * O próprio funcionário declara um período em escala: cada dia de trabalho sem nenhuma marcação
     * recebe os quatro horários da escala, com uma justificativa só.
     */
    @PostMapping("/periodo")
    public ResponseEntity<ResultadoDeclaracaoPeriodoDTO> declararPeriodo(
            @AuthenticationPrincipal Usuario usuario, @RequestBody DeclaracaoDePeriodoDTO pedido) {
        return ResponseEntity.ok(inclusoes.declararPeriodo(usuario, pedido));
    }

    /** As inclusões do próprio usuário. */
    @GetMapping
    public ResponseEntity<List<RegistroPontoDTO>> minhas(
            @AuthenticationPrincipal Usuario usuario,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(inclusoes.listar(matricula(usuario), pagina, tamanho));
    }

    /** O RH e o administrador veem as inclusões de qualquer funcionário. */
    @GetMapping("/{matricula}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<RegistroPontoDTO>> de(
            @PathVariable String matricula,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(inclusoes.listar(matricula.trim(), pagina, tamanho));
    }

    private static String matricula(Usuario usuario) {
        return usuario.getFuncionario() != null
                ? usuario.getFuncionario().getMatricula()
                : usuario.getLogin();
    }
}
