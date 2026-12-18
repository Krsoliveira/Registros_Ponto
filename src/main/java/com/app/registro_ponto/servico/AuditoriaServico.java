package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.FuncionarioAuditoriaDTO;
import com.app.registro_ponto.dto.InclusaoAuditoriaDTO;
import com.app.registro_ponto.dto.MarcacaoAuditoriaDTO;
import com.app.registro_ponto.dto.PaginaDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consultas do perfil AUDITOR. A de marcações devolve a coordenada e, por isso, grava um evento na
 * trilha NA MESMA transação: se o rastro não puder ser gravado, a consulta falha e nada sai.
 */
@Service
public class AuditoriaServico {

    public static final int TAMANHO_PADRAO_DA_PAGINA = 50;
    public static final int TAMANHO_MAXIMO_DA_PAGINA = 200;
    static final int DIAS_MAXIMOS_DO_PERIODO = 366;
    private static final int TAMANHO_MAXIMO_DA_BUSCA = 60;

    private final FuncionarioRepositorio funcionarios;
    private final RegistroPontoRepositorio registros;
    private final TrilhaServico trilha;
    private final TratamentoMarcacaoRepositorio tratamentos;
    private final MarcacoesEfetivas efetivas;

    public AuditoriaServico(
            FuncionarioRepositorio funcionarios,
            RegistroPontoRepositorio registros,
            TrilhaServico trilha,
            TratamentoMarcacaoRepositorio tratamentos,
            MarcacoesEfetivas efetivas) {
        this.funcionarios = funcionarios;
        this.registros = registros;
        this.trilha = trilha;
        this.tratamentos = tratamentos;
        this.efetivas = efetivas;
    }

    /** Lista de funcionários (CPF mascarado). Não traz localização, então não gera evento. */
    @Transactional(readOnly = true)
    public PaginaDTO<FuncionarioAuditoriaDTO> listarFuncionarios(
            String busca, int pagina, int tamanho) {
        PageRequest pedido = pedido(pagina, tamanho, Sort.by("nome").ascending());
        Page<Funcionario> resultado =
                busca == null || busca.isBlank()
                        ? funcionarios.findAll(pedido)
                        : funcionarios.buscarPorNomeOuMatricula(termoDeBusca(busca), pedido);
        return pagina(resultado.map(FuncionarioAuditoriaDTO::de));
    }

    /**
     * Marcações de um funcionário em um período, com coordenada. Grava o evento de consulta antes
     * de devolver: quem consultou, de quem, o período e quantas marcações (e quantas com
     * localização) saíram. A coordenada em si nunca vai para a trilha.
     */
    @Transactional
    public PaginaDTO<MarcacaoAuditoriaDTO> consultarMarcacoes(
            Usuario auditor,
            String matricula,
            String inicioTexto,
            String fimTexto,
            int pagina,
            int tamanho) {
        if (matricula == null || matricula.isBlank()) {
            throw new IllegalArgumentException("Informe a matrícula do funcionário.");
        }
        LocalDate inicio = data(inicioTexto, "inicial");
        LocalDate fim = data(fimTexto, "final");
        validarPeriodo(inicio, fim);
        Funcionario funcionario =
                funcionarios
                        .findByMatricula(matricula.trim())
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));

        Page<RegistroPonto> encontradas =
                registros.findByFuncionarioIdAndHoraMarcacaoBetween(
                        funcionario.getId(),
                        inicio.atStartOfDay(),
                        fim.atTime(LocalTime.MAX),
                        pedido(pagina, tamanho, Sort.by("horaMarcacao", "id").ascending()));
        List<RegistroPonto> itens = encontradas.getContent();
        long comLocalizacao =
                itens.stream()
                        .filter(r -> r.getLatitude() != null && r.getLongitude() != null)
                        .count();

        trilha.registrar(
                TipoEvento.CONSULTA_LOCALIZACAO,
                auditor,
                funcionario,
                "periodo=%s/%s;pagina=%d;tamanho=%d;marcacoes=%d;com_localizacao=%d"
                        .formatted(
                                inicio,
                                fim,
                                encontradas.getNumber(),
                                encontradas.getSize(),
                                itens.size(),
                                comLocalizacao));
        // O que o RH desconsiderou continua na consulta, marcado e com o motivo (ADR-0010).
        Map<Long, String> motivos =
                efetivas.motivosDeRegistros(itens.stream().map(RegistroPonto::getId).toList());
        return pagina(encontradas.map(r -> MarcacaoAuditoriaDTO.de(r, motivos.get(r.getId()))));
    }

    /**
     * As inclusões de marcação esquecida do período, com a justificativa. Elas não têm coordenada,
     * então esta consulta não gera o evento de consulta de localização.
     */
    @Transactional(readOnly = true)
    public PaginaDTO<InclusaoAuditoriaDTO> consultarInclusoes(
            String matricula, String inicioTexto, String fimTexto, int pagina, int tamanho) {
        if (matricula == null || matricula.isBlank()) {
            throw new IllegalArgumentException("Informe a matrícula do funcionário.");
        }
        LocalDate inicio = data(inicioTexto, "inicial");
        LocalDate fim = data(fimTexto, "final");
        validarPeriodo(inicio, fim);
        Funcionario funcionario =
                funcionarios
                        .findByMatricula(matricula.trim())
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        Page<TratamentoMarcacao> encontradas =
                tratamentos.findByFuncionarioIdAndHoraDeclaradaBetween(
                        funcionario.getId(),
                        inicio.atStartOfDay(),
                        fim.atTime(LocalTime.MAX),
                        pedido(pagina, tamanho, Sort.by("horaDeclarada", "id").ascending()));
        Map<Long, String> motivos =
                efetivas.motivosDeInclusoes(
                        encontradas.getContent().stream().map(TratamentoMarcacao::getId).toList());
        return pagina(encontradas.map(t -> InclusaoAuditoriaDTO.de(t, motivos.get(t.getId()))));
    }

    private static PageRequest pedido(int pagina, int tamanho, Sort ordem) {
        int tamanhoLimitado = Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO_DA_PAGINA);
        return PageRequest.of(Math.max(pagina, 0), tamanhoLimitado, ordem);
    }

    private static <T> PaginaDTO<T> pagina(Page<T> p) {
        return new PaginaDTO<>(
                p.getContent(),
                p.getNumber(),
                p.getSize(),
                p.getTotalElements(),
                p.getTotalPages());
    }

    private static LocalDate data(String texto, String qual) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("Informe a data " + qual + " (AAAA-MM-DD).");
        }
        try {
            return LocalDate.parse(texto.trim());
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Data " + qual + " inválida. Use AAAA-MM-DD.");
        }
    }

    private static void validarPeriodo(LocalDate inicio, LocalDate fim) {
        if (inicio.isAfter(fim)) {
            throw new IllegalArgumentException("A data inicial deve ser anterior à final.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) > DIAS_MAXIMOS_DO_PERIODO) {
            throw new IllegalArgumentException(
                    "O período não pode passar de " + DIAS_MAXIMOS_DO_PERIODO + " dias.");
        }
    }

    /** Termo para o LIKE: minúsculas, {@code %}, {@code _} e {@code \\} do usuário escapados. */
    static String termoDeBusca(String busca) {
        String limpo = busca.trim();
        if (limpo.length() > TAMANHO_MAXIMO_DA_BUSCA) {
            limpo = limpo.substring(0, TAMANHO_MAXIMO_DA_BUSCA);
        }
        String escapado =
                limpo.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");
        return "%" + escapado + "%";
    }
}
