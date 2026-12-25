package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.AnaliseDeMarcacoes;
import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dominio.TextoLivre;
import com.app.registro_ponto.dto.DeclaracaoDePeriodoDTO;
import com.app.registro_ponto.dto.InclusaoDeMarcacaoRequestDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.dto.ResultadoDeclaracaoPeriodoDTO;
import com.app.registro_ponto.modelo.Escala;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.EscalaRepositorio;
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
import java.util.UUID;
import java.util.function.Predicate;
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
    private final EscalaRepositorio escalas;
    private final JornadaServico jornada;

    public InclusaoDeMarcacaoServico(
            @Value("${app.tratamento.inclusao-pelo-funcionario:false}") boolean habilitada,
            Clock relogio,
            FuncionarioRepositorio funcionarios,
            TratamentoMarcacaoRepositorio tratamentos,
            MarcacoesEfetivas efetivas,
            TrilhaServico trilha,
            RegistroPontoServico registroPontoServico,
            EscalaRepositorio escalas,
            JornadaServico jornada) {
        this.habilitada = habilitada;
        this.relogio = relogio;
        this.funcionarios = funcionarios;
        this.tratamentos = tratamentos;
        this.efetivas = efetivas;
        this.trilha = trilha;
        this.registroPontoServico = registroPontoServico;
        this.escalas = escalas;
        this.jornada = jornada;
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
        if (novas.stream()
                .map(n -> n.hora().toLocalDate())
                .distinct()
                .anyMatch(dia -> jornada.feriasAte(funcionario.getId(), dia).isPresent())) {
            throw new IllegalArgumentException("Para registrar trabalho em férias, procure o RH.");
        }
        exigirDiasNaoTratados(funcionario, novas);
        exigirSequenciaCoerente(funcionario, novas);
        return gravar(ator, funcionario, novas, justificativa, "", null);
    }

    /**
     * Grava as inclusões de um pedido de tratamento do RH, já conferidas por quem chama (coerência
     * do dia, janela e bloqueio do funcionário). Entra na transação do tratamento e leva o mesmo
     * {@code pedido_id} das desconsiderações.
     */
    List<RegistroPontoDTO> gravarDoTratamento(
            Usuario ator, Funcionario funcionario, List<Nova> novas, String motivo, UUID pedidoId) {
        return gravar(ator, funcionario, novas, motivo, ";pedido=" + pedidoId, pedidoId);
    }

    /**
     * Declara um período em escala: cada dia de trabalho sem nenhuma marcação recebe os quatro
     * horários da escala, com uma justificativa só. Dia com qualquer marcação é pulado, e se nenhum
     * dia for preenchido nada é gravado. O período é lido uma vez, sem consulta por dia.
     */
    @Transactional
    public ResultadoDeclaracaoPeriodoDTO declararPeriodo(
            Usuario ator, DeclaracaoDePeriodoDTO pedido) {
        exigirHabilitada();
        if (pedido == null) {
            throw new IllegalArgumentException("Informe o período a declarar.");
        }
        String justificativa = justificativaValida(pedido.justificativa());
        exigirPeriodoValido(pedido.inicio(), pedido.fim());
        // Só depois do que não depende do banco: um pedido inválido não chega a segurar a linha.
        Funcionario funcionario = funcionarioDoAtor(ator);
        registroPontoServico.exigirCadastroCompleto(funcionario);
        Escala escala = escalaDoFuncionario(funcionario, pedido);
        return preencher(ator, funcionario, escala, pedido, justificativa);
    }

    private ResultadoDeclaracaoPeriodoDTO preencher(
            Usuario ator,
            Funcionario funcionario,
            Escala escala,
            DeclaracaoDePeriodoDTO pedido,
            String justificativa) {
        Predicate<LocalDate> diaDeTrabalho =
                jornada.diasDeTrabalho(funcionario, pedido.inicio(), pedido.fim());
        Set<LocalDate> diasComMarcacao =
                diasComMarcacao(funcionario, pedido.inicio(), pedido.fim());
        Set<LocalDate> diasTratados = diasTratados(funcionario, pedido.inicio(), pedido.fim());
        Set<LocalDate> escalaLongaDemais =
                jornada.diasEmQueExcedeOPadrao(
                        funcionario, pedido.inicio(), pedido.fim(), escala.minutosDeTrabalho());
        Instant agora = Instant.now(relogio);
        List<Nova> novas = new ArrayList<>();
        List<String> preenchidos = new ArrayList<>();
        List<String> ignorados = new ArrayList<>();
        for (LocalDate dia = pedido.inicio(); !dia.isAfter(pedido.fim()); dia = dia.plusDays(1)) {
            if (!diaDeTrabalho.test(dia)) {
                continue;
            }
            String rotulo = dia.format(FMT_DATA);
            if (diasTratados.contains(dia)) {
                ignorados.add(rotulo + ": o RH tratou as marcações desse dia");
                continue;
            }
            if (diasComMarcacao.contains(dia)) {
                ignorados.add(rotulo + ": já havia marcação");
                continue;
            }
            if (escalaLongaDemais.contains(dia)) {
                ignorados.add(rotulo + ": a escala é mais longa que a jornada desse dia");
                continue;
            }
            List<Nova> doDia = horariosDoDia(escala, dia, agora);
            if (doDia == null) {
                ignorados.add(rotulo + ": horário da escala ainda não passou");
                continue;
            }
            novas.addAll(doDia);
            preenchidos.add(rotulo);
        }
        if (!novas.isEmpty()) {
            gravar(ator, funcionario, novas, justificativa, ";escala=" + escala.getId(), null);
        }
        return new ResultadoDeclaracaoPeriodoDTO(preenchidos, ignorados, novas.size());
    }

    private Escala escalaDoFuncionario(Funcionario funcionario, DeclaracaoDePeriodoDTO pedido) {
        if (pedido.escalaId() == null || funcionario.getEstabelecimento() == null) {
            throw new IllegalArgumentException("Escala não encontrada.");
        }
        return escalas.findByIdAndEstabelecimentoIdAndAtivaTrue(
                        pedido.escalaId(), funcionario.getEstabelecimento().getId())
                .orElseThrow(() -> new IllegalArgumentException("Escala não encontrada."));
    }

    private void exigirPeriodoValido(LocalDate inicio, LocalDate fim) {
        if (inicio == null || fim == null) {
            throw new IllegalArgumentException("Informe o início e o fim do período.");
        }
        if (fim.isBefore(inicio)) {
            throw new IllegalArgumentException("O fim do período não pode ser antes do início.");
        }
        // A janela de 30 dias já limita o período a 31 dias (124 inclusões): não há teto à parte.
        LocalDate hoje = LocalDate.now(relogio);
        if (fim.isAfter(hoje)) {
            throw new IllegalArgumentException("Só é possível declarar dias que já passaram.");
        }
        if (inicio.isBefore(hoje.minusDays(JanelaDeTratamento.DIAS))) {
            throw new IllegalArgumentException(
                    "Só é possível incluir marcações dos últimos %d dias."
                            .formatted(JanelaDeTratamento.DIAS));
        }
    }

    private Set<LocalDate> diasComMarcacao(
            Funcionario funcionario, LocalDate inicio, LocalDate fim) {
        Set<LocalDate> dias = new HashSet<>();
        efetivas.doFuncionario(
                        funcionario.getId(), inicio.atStartOfDay(), fim.atTime(LocalTime.MAX))
                .forEach(m -> dias.add(m.getHoraMarcacao().toLocalDate()));
        return dias;
    }

    private Set<LocalDate> diasTratados(Funcionario funcionario, LocalDate inicio, LocalDate fim) {
        return efetivas.diasTratados(
                funcionario.getId(), inicio.atStartOfDay(), fim.atTime(LocalTime.MAX));
    }

    /** Os quatro horários da escala no dia, ou {@code null} se algum ainda não passou. */
    private List<Nova> horariosDoDia(Escala escala, LocalDate dia, Instant agora) {
        List<Nova> doDia = new ArrayList<>();
        Map<TipoMarcacao, LocalTime> horarios = new LinkedHashMap<>();
        horarios.put(TipoMarcacao.ENTRADA, escala.getEntrada());
        horarios.put(TipoMarcacao.SAIDA_INTERVALO, escala.getSaidaIntervalo());
        horarios.put(TipoMarcacao.RETORNO_INTERVALO, escala.getRetornoIntervalo());
        horarios.put(TipoMarcacao.SAIDA_FINAL, escala.getSaidaFinal());
        for (Map.Entry<TipoMarcacao, LocalTime> horario : horarios.entrySet()) {
            LocalDateTime hora = dia.atTime(horario.getValue()).truncatedTo(ChronoUnit.MINUTES);
            ZonedDateTime zonada = ZonedDateTime.of(hora, relogio.getZone());
            if (!zonada.toLocalDateTime().equals(hora)) {
                throw new IllegalArgumentException("Esse horário não existe no fuso da aplicação.");
            }
            if (!zonada.toInstant().isBefore(agora)) {
                return null;
            }
            short fuso = (short) (zonada.getOffset().getTotalSeconds() / SEGUNDOS_POR_MINUTO);
            doDia.add(new Nova(hora, horario.getKey(), zonada.toInstant(), fuso));
        }
        return doDia;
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
        Page<TratamentoMarcacao> encontradas =
                tratamentos.findByFuncionarioIdOrderByHoraDeclaradaDescIdDesc(f.getId(), pedido);
        Map<Long, String> motivos =
                efetivas.motivosDeInclusoes(
                        encontradas.getContent().stream().map(TratamentoMarcacao::getId).toList());
        return encontradas.map(
                t -> registroPontoServico.paraDTO(t).desconsiderada(motivos.get(t.getId())));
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
        return justificativaValida(pedido == null ? null : pedido.justificativa());
    }

    private static String justificativaValida(String justificativa) {
        String texto = justificativa == null ? "" : justificativa.trim();
        if (TextoLivre.tamanho(texto) < JUSTIFICATIVA_MINIMA
                || !TextoLivre.temLetraOuDigito(texto)) {
            throw new IllegalArgumentException(
                    "Explique por que a marcação ficou de fora (mínimo de %d caracteres)."
                            .formatted(JUSTIFICATIVA_MINIMA));
        }
        if (TextoLivre.tamanho(texto) > JUSTIFICATIVA_MAXIMA) {
            throw new IllegalArgumentException(
                    "A justificativa tem no máximo %d caracteres.".formatted(JUSTIFICATIVA_MAXIMA));
        }
        if (TextoLivre.temControle(texto)) {
            throw new IllegalArgumentException("A justificativa tem caracteres inválidos.");
        }
        return texto;
    }

    private List<Nova> novasValidas(InclusaoDeMarcacaoRequestDTO pedido) {
        return novasValidas(pedido == null ? null : pedido.marcacoes());
    }

    /** Lê e confere os horários sem tocar o banco: tipo, hora, passado, janela e repetidas. */
    List<Nova> novasValidas(List<InclusaoDeMarcacaoRequestDTO.NovaMarcacao> marcacoes) {
        if (marcacoes == null || marcacoes.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma marcação.");
        }
        if (marcacoes.size() > MARCACOES_POR_PEDIDO) {
            throw new IllegalArgumentException(
                    "No máximo %d marcações por pedido.".formatted(MARCACOES_POR_PEDIDO));
        }
        Instant agora = Instant.now(relogio);
        LocalDate hoje = LocalDate.now(relogio);
        List<Nova> novas = new ArrayList<>();
        Set<String> chaves = new HashSet<>();
        for (InclusaoDeMarcacaoRequestDTO.NovaMarcacao item : marcacoes) {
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

    /** RN-15: o funcionário não desfaz o tratamento incluindo de novo no dia que o RH tratou. */
    private void exigirDiasNaoTratados(Funcionario funcionario, List<Nova> novas) {
        List<LocalDate> dias = novas.stream().map(n -> n.hora().toLocalDate()).sorted().toList();
        Set<LocalDate> tratados = diasTratados(funcionario, dias.get(0), dias.get(dias.size() - 1));
        for (LocalDate dia : dias) {
            if (tratados.contains(dia)) {
                throw new IllegalArgumentException(
                        "O RH tratou as marcações de %s. Peça ao RH que faça a inclusão."
                                .formatted(dia.format(FMT_DATA)));
            }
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
        int semParAntes = AnaliseDeMarcacoes.quantasSemPar(dia, hoje, antes);
        int semParDepois = AnaliseDeMarcacoes.quantasSemPar(dia, hoje, depois);
        if (semParDepois > semParAntes) {
            throw new IllegalArgumentException(
                    ("Essas marcações deixariam o dia %s incoerente: entrada e saída precisam"
                                    + " alternar. Confira as marcações do dia e inclua, juntas, as que faltam.")
                            .formatted(dia.format(FMT_DATA)));
        }
    }

    private static List<AnaliseDeMarcacoes.Marca> marcas(List<Marcacao> marcacoes) {
        return marcacoes.stream()
                .map(m -> new AnaliseDeMarcacoes.Marca(m.getHoraMarcacao(), m.getTipoMarcacao()))
                .toList();
    }

    // ── Gravação ────────────────────────────────────────────────────────────

    private List<RegistroPontoDTO> gravar(
            Usuario ator,
            Funcionario funcionario,
            List<Nova> novas,
            String justificativa,
            String origem,
            UUID pedidoId) {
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
                                    ator,
                                    pedidoId));
            // Sem rastro não há inclusão: a trilha é gravada na mesma transação (MANDATORY).
            trilha.registrar(
                    TipoEvento.INCLUSAO_DE_MARCACAO,
                    ator,
                    funcionario,
                    "tratamento=%d;tipo=%s;hora=%s%s"
                            .formatted(t.getId(), nova.tipo(), nova.hora(), origem));
            gravadas.add(registroPontoServico.paraDTO(t));
        }
        return gravadas;
    }

    record Nova(LocalDateTime hora, TipoMarcacao tipo, Instant instante, short fuso) {}
}
