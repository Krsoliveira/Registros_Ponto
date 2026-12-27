package com.app.registro_ponto.controlador;

import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.servico.EspelhoPdf;
import com.app.registro_ponto.servico.EspelhoServico;
import com.app.registro_ponto.servico.PermissaoServico;
import java.time.YearMonth;
import java.util.regex.Pattern;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * O espelho de ponto do mês em PDF (#231). Cada um baixa o próprio; o de outra pessoa, só quem tem
 * a permissão de cadastro. O auditor baixa o de quem informar, e a emissão fica no log.
 */
@RestController
@RequestMapping("/api/espelho")
public class EspelhoControlador {

    private static final Pattern MES = Pattern.compile("20\\d{2}-(0[1-9]|1[0-2])");
    private static final Pattern FORA_DO_NOME_DE_ARQUIVO = Pattern.compile("[^A-Za-z0-9_-]");

    private final EspelhoServico espelho;
    private final EspelhoPdf pdf;
    private final PermissaoServico permissoes;

    public EspelhoControlador(EspelhoServico espelho, EspelhoPdf pdf, PermissaoServico permissoes) {
        this.espelho = espelho;
        this.pdf = pdf;
        this.permissoes = permissoes;
    }

    @GetMapping
    public ResponseEntity<byte[]> baixar(
            @AuthenticationPrincipal Usuario logado,
            @RequestParam String mes,
            @RequestParam(required = false) String matricula) {
        // Antes de qualquer busca: a recusa não pode revelar se a matrícula existe.
        String alvo = matriculaAutorizada(logado, matricula);
        EspelhoMensal dados = espelho.montar(alvo, mesInformado(mes));
        byte[] arquivo = pdf.desenhar(dados);
        EventosDeSeguranca.espelhoEmitido(
                dados.identificacao().funcionarioId(), logado.getId(), dados.mes());
        String nome =
                "espelho-"
                        + FORA_DO_NOME_DE_ARQUIVO.matcher(alvo).replaceAll("_")
                        + "-"
                        + dados.mes()
                        + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(nome).build().toString())
                .body(arquivo);
    }

    private String matriculaAutorizada(Usuario logado, String informada) {
        String propria =
                logado.getFuncionario() == null ? null : logado.getFuncionario().getMatricula();
        if (logado.getPerfil() == Usuario.Perfil.AUDITOR) {
            if (informada == null || informada.isBlank()) {
                throw new IllegalArgumentException("Informe a matrícula do funcionário.");
            }
            return informada.trim();
        }
        if (informada == null || informada.isBlank()) {
            if (propria == null) {
                throw new IllegalArgumentException("Informe a matrícula do funcionário.");
            }
            return propria;
        }
        String alvo = informada.trim();
        if (!alvo.equals(propria) && !permissoes.temRecurso("FUNCIONARIO_CRUD")) {
            throw new AccessDeniedException("Sem permissão para o espelho de outra pessoa.");
        }
        return alvo;
    }

    private static YearMonth mesInformado(String mes) {
        if (!MES.matcher(mes).matches()) {
            throw new IllegalArgumentException("Mês inválido. Use AAAA-MM.");
        }
        return YearMonth.parse(mes);
    }
}
