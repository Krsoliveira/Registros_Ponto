package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dto.FuncionarioAuditoriaDTO;
import com.app.registro_ponto.dto.InclusaoAuditoriaDTO;
import com.app.registro_ponto.dto.MarcacaoAuditoriaDTO;
import com.app.registro_ponto.dto.PaginaDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.AuditoriaServico;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Consultas do auditor: somente leitura, e a de marcações deixa rastro na trilha. */
@RestController
@RequestMapping("/api/auditoria")
@PreAuthorize("hasAuthority('ROLE_AUDITOR')")
public class AuditoriaControlador {

    private final AuditoriaServico auditoria;

    public AuditoriaControlador(AuditoriaServico auditoria) {
        this.auditoria = auditoria;
    }

    @GetMapping("/funcionarios")
    public ResponseEntity<PaginaDTO<FuncionarioAuditoriaDTO>> funcionarios(
            @RequestParam(required = false) String busca,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + AuditoriaServico.TAMANHO_PADRAO_DA_PAGINA)
                    int tamanho) {
        return ResponseEntity.ok(auditoria.listarFuncionarios(busca, pagina, tamanho));
    }

    /** As inclusões de marcação esquecida do período, com a justificativa. */
    @GetMapping("/inclusoes")
    public ResponseEntity<PaginaDTO<InclusaoAuditoriaDTO>> inclusoes(
            @RequestParam(required = false) String matricula,
            @RequestParam(required = false) String inicio,
            @RequestParam(required = false) String fim,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + AuditoriaServico.TAMANHO_PADRAO_DA_PAGINA)
                    int tamanho) {
        return ResponseEntity.ok(
                auditoria.consultarInclusoes(matricula, inicio, fim, pagina, tamanho));
    }

    @GetMapping("/marcacoes")
    public ResponseEntity<PaginaDTO<MarcacaoAuditoriaDTO>> marcacoes(
            @AuthenticationPrincipal Usuario auditor,
            @RequestParam(required = false) String matricula,
            @RequestParam(required = false) String inicio,
            @RequestParam(required = false) String fim,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + AuditoriaServico.TAMANHO_PADRAO_DA_PAGINA)
                    int tamanho) {
        return ResponseEntity.ok(
                auditoria.consultarMarcacoes(auditor, matricula, inicio, fim, pagina, tamanho));
    }
}
