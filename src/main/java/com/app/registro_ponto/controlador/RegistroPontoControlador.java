package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dto.BaterPontoRequestDTO;
import com.app.registro_ponto.dto.PendenciaDeMarcacaoDTO;
import com.app.registro_ponto.dto.PendenciasDaPessoaDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.dto.ResumoDTO;
import com.app.registro_ponto.dto.TiposDisponiveisDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.servico.BancoHorasServico;
import com.app.registro_ponto.servico.InclusaoDeMarcacaoServico;
import com.app.registro_ponto.servico.PaginacaoDaApi;
import com.app.registro_ponto.servico.PendenciasDaEquipeServico;
import com.app.registro_ponto.servico.RegistroPontoServico;
import com.app.registro_ponto.servico.TratamentoDeMarcacaoServico;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ponto")
public class RegistroPontoControlador {

    /** Período máximo do resumo: o cálculo carrega as marcações do período inteiro. */
    private static final int DIAS_MAXIMOS_DO_PERIODO = 366;

    private final RegistroPontoServico registroPontoServico;
    private final BancoHorasServico bancoHorasServico;
    private final InclusaoDeMarcacaoServico inclusoes;
    private final PendenciasDaEquipeServico pendenciasDaEquipe;
    private final TratamentoDeMarcacaoServico tratamentos;
    private final Clock relogio;

    public RegistroPontoControlador(
            RegistroPontoServico registroPontoServico,
            BancoHorasServico bancoHorasServico,
            InclusaoDeMarcacaoServico inclusoes,
            PendenciasDaEquipeServico pendenciasDaEquipe,
            TratamentoDeMarcacaoServico tratamentos,
            Clock relogio) {
        this.registroPontoServico = registroPontoServico;
        this.bancoHorasServico = bancoHorasServico;
        this.inclusoes = inclusoes;
        this.pendenciasDaEquipe = pendenciasDaEquipe;
        this.tratamentos = tratamentos;
        this.relogio = relogio;
    }

    @GetMapping("/tipos-disponiveis")
    public ResponseEntity<TiposDisponiveisDTO> tiposDisponiveis(
            @AuthenticationPrincipal Usuario usuario) {
        TiposDisponiveisDTO tipos =
                registroPontoServico.getTiposDisponiveis(resolverMatricula(usuario));
        tipos.setInclusaoDeMarcacaoHabilitada(inclusoes.habilitada());
        tipos.setTratamentoDeMarcacaoHabilitado(tratamentos.habilitada());
        tipos.setDiasDaJanelaDeInclusao(JanelaDeTratamento.DIAS);
        return ResponseEntity.ok(tipos);
    }

    /** As marcações incompletas do próprio usuário (só avisa; nunca bloqueia a marcação). */
    @GetMapping("/pendencias")
    public ResponseEntity<List<PendenciaDeMarcacaoDTO>> minhasPendencias(
            @AuthenticationPrincipal Usuario usuario) {
        return ResponseEntity.ok(
                registroPontoServico.pendenciasDeMarcacao(resolverMatricula(usuario)));
    }

    /** O RH (e o administrador) vê as pendências de qualquer funcionário. */
    @GetMapping("/pendencias/{matricula}")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<PendenciaDeMarcacaoDTO>> pendenciasDe(
            @PathVariable String matricula) {
        return ResponseEntity.ok(registroPontoServico.pendenciasDeMarcacao(matricula.trim()));
    }

    /** O RH (e o administrador) vê quem da equipe tem marcação incompleta, só quem tem. */
    @GetMapping("/pendencias-da-equipe")
    @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')")
    public ResponseEntity<List<PendenciasDaPessoaDTO>> pendenciasDaEquipe(
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(
                pendenciasDaEquipe.listar(PaginacaoDaApi.pedido(pagina, tamanho)));
    }

    @PostMapping("/bater")
    public ResponseEntity<String> baterPonto(
            @AuthenticationPrincipal Usuario usuario, @RequestBody BaterPontoRequestDTO req) {
        return ResponseEntity.ok(registroPontoServico.baterPonto(resolverMatricula(usuario), req));
    }

    @GetMapping("/registros")
    public ResponseEntity<List<RegistroPontoDTO>> listarRegistros(
            @AuthenticationPrincipal Usuario usuario,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "" + PaginacaoDaApi.TAMANHO_MAXIMO) int tamanho) {
        return PaginacaoDaApi.resposta(
                registroPontoServico.listarRegistros(resolverMatricula(usuario), pagina, tamanho));
    }

    @GetMapping("/resumo")
    public ResponseEntity<ResumoDTO> resumo(
            @AuthenticationPrincipal Usuario usuario,
            @RequestParam(defaultValue = "week") String filtro,
            @RequestParam(required = false) String matricula,
            @RequestParam(required = false) String dataInicio,
            @RequestParam(required = false) String dataFim) {
        LocalDateTime fim;
        LocalDateTime inicio;

        if (filtro.equalsIgnoreCase("custom")) {
            if (dataInicio == null
                    || dataFim == null
                    || dataInicio.isBlank()
                    || dataFim.isBlank()) {
                throw new IllegalArgumentException(
                        "Informe as datas de início e fim para o período personalizado.");
            }
            try {
                inicio = LocalDate.parse(dataInicio).atStartOfDay();
                fim = LocalDate.parse(dataFim).atTime(LocalTime.MAX);
            } catch (Exception e) {
                throw new IllegalArgumentException("Formato de data inválido. Use AAAA-MM-DD.");
            }
            if (inicio.isAfter(fim)) {
                throw new IllegalArgumentException(
                        "A data de início deve ser anterior à data de fim.");
            }
            if (ChronoUnit.DAYS.between(inicio, fim) > DIAS_MAXIMOS_DO_PERIODO) {
                throw new IllegalArgumentException(
                        "O período não pode passar de " + DIAS_MAXIMOS_DO_PERIODO + " dias.");
            }
        } else {
            fim = LocalDateTime.now(relogio);
            inicio =
                    filtro.equalsIgnoreCase("month")
                            ? fim.with(TemporalAdjusters.firstDayOfMonth()).with(LocalTime.MIN)
                            : fim.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                                    .with(LocalTime.MIN);
        }

        String matriculaAlvo;
        if (usuario.getPerfil() == Usuario.Perfil.ADMIN) {
            if (matricula == null || matricula.isBlank()) {
                throw new IllegalArgumentException("Informe a matrícula do funcionário.");
            }
            matriculaAlvo = matricula.trim();
        } else {
            matriculaAlvo = resolverMatricula(usuario);
        }

        double saldo = bancoHorasServico.getSaldoAtual(matriculaAlvo);
        // Só o próprio funcionário e o auditor veem a coordenada: o administrador, nas marcações de
        // outra pessoa, recebe o resumo sem ela.
        boolean ocultarLocalizacao = !matriculaAlvo.equals(resolverMatricula(usuario));
        return ResponseEntity.ok(
                registroPontoServico.gerarResumo(
                        matriculaAlvo, inicio, fim, saldo, ocultarLocalizacao));
    }

    private String resolverMatricula(Usuario usuario) {
        return usuario.getFuncionario() != null
                ? usuario.getFuncionario().getMatricula()
                : usuario.getLogin();
    }
}
