package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.AnaliseDeMarcacoes;
import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dto.InclusaoDeMarcacaoRequestDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * O funcionário inclui a marcação que esqueceu de bater (tratamento, RN-08). PASSO DE TESTE: ele
 * escolhe o horário e <b>não há aprovação</b>, mas a justificativa é obrigatória, nada se altera
 * nem se apaga, e cada inclusão deixa um evento na trilha imutável, na mesma transação.
 *
 * <p>Fica desligada por padrão ({@code app.tratamento.inclusao-pelo-funcionario}); só o staging
 * liga até a validação jurídica. A marcação original nunca muda e a inclusão não entra na cadeia de
 * hash do REP. Toda regra é conferida antes de gravar qualquer linha: ou entra o pedido inteiro ou
 * nada.
 */
@Service
public class InclusaoDeMarcacaoServico {

    static final int JUSTIFICATIVA_MINIMA = 10;
    static final int JUSTIFICATIVA_MAXIMA = 500;
    static final int MARCACOES_POR_PEDIDO = 6;

    private static final DateTimeFormatter FMT_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int SEGUNDOS_POR_MINUTO = 60;

    private final boolean habilitada;
    private final Clock relogio;
    private final FuncionarioRepositorio funcionarios;
    private final TratamentoMarcacaoRepositorio tratamentos;
    private final MarcacoesEfetivas efetivas;
    private final TrilhaServico trilha;
    private final RegistroPontoServico registroPontoServico;

    public InclusaoDeMarcacaoServico(
            @Value("${app.tratamento.inclusao-pelo-funcionario:false}") boolean habilitada,
            Clock relogio,
            FuncionarioRepositorio funcionarios,
            TratamentoMarcacaoRepositorio tratamentos,
            MarcacoesEfetivas efetivas,
            TrilhaServico trilha,
            RegistroPontoServico registroPontoServico) {
        this.habilitada = habilitada;
        this.relogio = relogio;
        this.funcionarios = funcionarios;
        this.tratamentos = tratamentos;
        this.efetivas = efetivas;
        this.trilha = trilha;
        this.registroPontoServico = registroPontoServico;
    }

    public boolean habilitada() {
        return habilitada;
    }

    @Transactional
    public List<RegistroPontoDTO> incluir(Usuario ator, InclusaoDeMarcacaoRequestDTO pedido) {
        exigirHabilitada();
        Funcionario funcionario = funcionarioDoAtor(ator);
        registroPontoServico.exigirCadastroCompleto(funcionario);
        String justificativa = justificativaValida(pedido);
        List<Nova> novas = novasValidas(pedido);
        exigirSequenciaCoerente(funcionario, novas);
        return gravar(ator, funcionario, novas, justificativa);
    }

    /** As inclusões de um funcionário, da mais recente para a mais antiga. */
    @Transactional(readOnly = true)
    public Page<RegistroPontoDTO> listar(String matricula, int pagina, int tamanho) {
        Funcionario f =
                funcionarios
                        .findByMatricula(matricula)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        PageRequest pedido = PaginacaoDaApi.pedido(pagina, tamanho);
        return tratamentos
                .findByFuncionarioIdOrderByHoraDeclaradaDescIdDesc(f.getId(), pedido)
                .map(registroPontoServico::paraDTO);
    }

    // ── Regras (todas antes de gravar) ─────────────────────────────────────

    private void exigirHabilitada() {
        if (!habilitada) {
            throw new AccessDeniedException(
                    "A inclusão de marcação esquecida não está habilitada neste ambiente.");
        }
    }

    private Funcionario funcionarioDoAtor(Usuario ator) {
        if (ator.getFuncionario() == null) {
            throw new IllegalArgumentException(
                    "Só quem tem cadastro de funcionário pode incluir marcação.");
        }
        // Bloqueia a linha: dois pedidos simultâneos do mesmo funcionário se enfileiram e o segundo
        // lê o dia já gravado pelo primeiro.
        return funcionarios
                .findByIdParaMarcar(ator.getFuncionario().getId())
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    private static String justificativaValida(InclusaoDeMarcacaoRequestDTO pedido) {
        String texto =
                pedido == null || pedido.justificativa() == null
                        ? ""
                        : pedido.justificativa().trim();
        if (texto.length() < JUSTIFICATIVA_MINIMA) {
            throw new IllegalArgumentException(
                    "Explique por que a marcação ficou de fora (mínimo de %d caracteres)."
                            .formatted(JUSTIFICATIVA_MINIMA));
        }
        if (texto.length() > JUSTIFICATIVA_MAXIMA) {
            throw new IllegalArgumentException(
                    "A justificativa tem no máximo %d caracteres.".formatted(JUSTIFICATIVA_MAXIMA));
        }
        return texto;
    }

    private List<Nova> novasValidas(InclusaoDeMarcacaoRequestDTO pedido) {
        if (pedido == null || pedido.marcacoes() == null || pedido.marcacoes().isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma marcação.");
        }
        if (pedido.marcacoes().size() > MARCACOES_POR_PEDIDO) {
            throw new IllegalArgumentException(
                    "No máximo %d marcações por pedido.".formatted(MARCACOES_POR_PEDIDO));
        }
        Instant agora = Instant.now(relogio);
        LocalDate hoje = LocalDate.now(relogio);
        List<Nova> novas = new ArrayList<>();
        Set<String> chaves = new HashSet<>();
        for (InclusaoDeMarcacaoRequestDTO.NovaMarcacao item : pedido.marcacoes()) {
            Nova nova = nova(item, agora, hoje);
            if (!chaves.add(nova.hora() + "|" + nova.tipo())) {
                throw new IllegalArgumentException("Há marcações repetidas no pedido.");
            }
            novas.add(nova);
        }
        return novas;
    }

    private Nova nova(
            InclusaoDeMarcacaoRequestDTO.NovaMarcacao item, Instant agora, LocalDate hoje) {
        if (item == null) {
            throw new IllegalArgumentException("Marcação inválida.");
        }
        TipoMarcacao tipo = tipo(item.tipoMarcacao());
        LocalDateTime hora = hora(item.dataHora());
        ZoneId zona = relogio.getZone();
        ZonedDateTime zonada = ZonedDateTime.of(hora, zona);
        if (!zonada.toLocalDateTime().equals(hora)) {
            throw new IllegalArgumentException("Esse horário não existe no fuso da aplicação.");
        }
        Instant instante = zonada.toInstant();
        if (!instante.isBefore(agora)) {
            throw new IllegalArgumentException(
                    "O horário da marcação esquecida precisa ser anterior a agora.");
        }
        if (hora.toLocalDate().isBefore(hoje.minusDays(JanelaDeTratamento.DIAS))) {
            throw new IllegalArgumentException(
                    "Só é possível incluir marcações dos últimos %d dias."
                            .formatted(JanelaDeTratamento.DIAS));
        }
        short fuso = (short) (zonada.getOffset().getTotalSeconds() / SEGUNDOS_POR_MINUTO);
        return new Nova(hora, tipo, instante, fuso);
    }

    private static TipoMarcacao tipo(String texto) {
        try {
            return TipoMarcacao.valueOf(texto == null ? "" : texto.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de marcação inválido.");
        }
    }

    private static LocalDateTime hora(String texto) {
        try {
            return LocalDateTime.parse(texto == null ? "" : texto.trim())
                    .truncatedTo(ChronoUnit.MINUTES);
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Data e hora inválidas.");
        }
    }

    /**
     * Depois da inclusão, cada dia afetado não pode ficar com mais marcações sem par do que tinha,
     * e nenhuma marcação nova pode repetir uma que já existe. Quem esqueceu o intervalo inteiro
     * inclui a saída e o retorno no mesmo pedido.
     */
    private void exigirSequenciaCoerente(Funcionario funcionario, List<Nova> novas) {
        Map<LocalDate, List<Nova>> porDia = new LinkedHashMap<>();
        novas.forEach(
                n -> porDia.computeIfAbsent(n.hora().toLocalDate(), d -> new ArrayList<>()).add(n));
        porDia.forEach((dia, dasNovas) -> exigirDiaCoerente(funcionario, dia, dasNovas));
    }

    private void exigirDiaCoerente(Funcionario funcionario, LocalDate dia, List<Nova> dasNovas) {
        List<Marcacao> existentes =
                efetivas.doFuncionario(
                        funcionario.getId(), dia.atStartOfDay(), dia.atTime(LocalTime.MAX));
        List<AnaliseDeMarcacoes.Marca> antes = marcas(existentes);
        List<AnaliseDeMarcacoes.Marca> depois = new ArrayList<>(antes);
        for (Nova nova : dasNovas) {
            AnaliseDeMarcacoes.Marca marca = new AnaliseDeMarcacoes.Marca(nova.hora(), nova.tipo());
            if (antes.contains(marca)) {
                throw new IllegalArgumentException(
                        "Já existe uma marcação igual em %s.".formatted(dia.format(FMT_DATA)));
            }
            depois.add(marca);
        }
        LocalDate hoje = LocalDate.now(relogio);
        int semParAntes = marcasSemPar(dia, hoje, antes);
        int semParDepois = marcasSemPar(dia, hoje, depois);
        if (semParDepois > semParAntes) {
            throw new IllegalArgumentException(
                    ("Essas marcações deixariam o dia %s incoerente: entrada e saída precisam"
                                    + " alternar. Confira as marcações do dia e inclua, juntas, as que faltam.")
                            .formatted(dia.format(FMT_DATA)));
        }
    }

    /**
     * Dia passado precisa fechar o par entrada/saída. Hoje o expediente pode estar em curso: só
     * conta o que já está incoerente (saída sem entrada, duas entradas seguidas), para permitir
     * incluir a entrada esquecida sem aceitar uma sequência impossível.
     */
    private static int marcasSemPar(
            LocalDate dia, LocalDate hoje, List<AnaliseDeMarcacoes.Marca> marcas) {
        if (dia.isBefore(hoje)) {
            return AnaliseDeMarcacoes.pendenciasDosDiasFechados(marcas, hoje).size();
        }
        return AnaliseDeMarcacoes.incoerenciasDoDiaEmCurso(dia, marcas).size();
    }

    private static List<AnaliseDeMarcacoes.Marca> marcas(List<Marcacao> marcacoes) {
        return marcacoes.stream()
                .map(m -> new AnaliseDeMarcacoes.Marca(m.getHoraMarcacao(), m.getTipoMarcacao()))
                .toList();
    }

    // ── Gravação ────────────────────────────────────────────────────────────

    private List<RegistroPontoDTO> gravar(
            Usuario ator, Funcionario funcionario, List<Nova> novas, String justificativa) {
        Instant registradaEm = Instant.now(relogio);
        List<RegistroPontoDTO> gravadas = new ArrayList<>();
        for (Nova nova : novas) {
            TratamentoMarcacao t =
                    tratamentos.save(
                            new TratamentoMarcacao(
                                    funcionario,
                                    funcionario.getEstabelecimento(),
                                    nova.tipo(),
                                    nova.instante(),
                                    nova.fuso(),
                                    nova.hora(),
                                    justificativa,
                                    registradaEm,
                                    ator));
            // Sem rastro não há inclusão: a trilha é gravada na mesma transação (MANDATORY).
            trilha.registrar(
                    TipoEvento.INCLUSAO_DE_MARCACAO,
                    ator,
                    funcionario,
                    "tratamento=%d;tipo=%s;hora=%s".formatted(t.getId(), nova.tipo(), nova.hora()));
            gravadas.add(registroPontoServico.paraDTO(t));
        }
        return gravadas;
    }

    private record Nova(LocalDateTime hora, TipoMarcacao tipo, Instant instante, short fuso) {}
}
