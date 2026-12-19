package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.AnaliseDeMarcacoes;
import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dominio.TextoLivre;
import com.app.registro_ponto.dto.MarcacaoParaTratarDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.dto.TratamentoRequestDTO;
import com.app.registro_ponto.dto.TratamentoResultadoDTO;
import com.app.registro_ponto.modelo.DesconsideracaoMarcacao;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.OrigemDaMarcacao;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.DesconsideracaoMarcacaoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import com.app.registro_ponto.repositorio.TratamentoMarcacaoRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * O RH desconsidera marcações erradas de outra pessoa (ADR-0010). A original continua gravada e
 * intacta, na cadeia de hash; só deixa de contar. Não há desfazer, então toda regra é conferida
 * antes de gravar qualquer linha, e cada desconsideração deixa um evento na trilha, na mesma
 * transação. Desligado por padrão ({@code app.tratamento.desconsideracao-pelo-rh}).
 *
 * <p>Quem pode chamar é decidido no controlador ({@code TRATAR_MARCACAO}).
 */
@Service
public class TratamentoDeMarcacaoServico {

    static final int MOTIVO_MINIMO = 10;
    static final int MOTIVO_MAXIMO = 500;
    static final int ALVOS_POR_PEDIDO = 6;

    /** Teto da lista do RH: hoje e os 30 dias anteriores, com folga sobre o uso real (#219). */
    static final int MARCACOES_POR_CONSULTA = 300;

    private static final DateTimeFormatter FMT_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final boolean habilitada;
    private final Clock relogio;
    private final FuncionarioRepositorio funcionarios;
    private final RegistroPontoRepositorio registros;
    private final TratamentoMarcacaoRepositorio inclusoes;
    private final DesconsideracaoMarcacaoRepositorio desconsideracoes;
    private final MarcacoesEfetivas efetivas;
    private final TrilhaServico trilha;
    private final InclusaoDeMarcacaoServico inclusao;
    private final RegistroPontoServico registroPontoServico;

    public TratamentoDeMarcacaoServico(
            @Value("${app.tratamento.desconsideracao-pelo-rh:false}") boolean habilitada,
            Clock relogio,
            FuncionarioRepositorio funcionarios,
            RegistroPontoRepositorio registros,
            TratamentoMarcacaoRepositorio inclusoes,
            DesconsideracaoMarcacaoRepositorio desconsideracoes,
            MarcacoesEfetivas efetivas,
            TrilhaServico trilha,
            InclusaoDeMarcacaoServico inclusao,
            RegistroPontoServico registroPontoServico) {
        this.habilitada = habilitada;
        this.relogio = relogio;
        this.funcionarios = funcionarios;
        this.registros = registros;
        this.inclusoes = inclusoes;
        this.desconsideracoes = desconsideracoes;
        this.efetivas = efetivas;
        this.trilha = trilha;
        this.inclusao = inclusao;
        this.registroPontoServico = registroPontoServico;
    }

    public boolean habilitada() {
        return habilitada;
    }

    /**
     * As marcações dos últimos {@value JanelaDeTratamento#DIAS} dias de outro funcionário, as que
     * contam e as já desconsideradas, para o RH escolher o que tratar. Só leitura: não segura a
     * linha do funcionário. Recusa o que o próprio tratamento recusaria (chave desligada, a própria
     * matrícula, conta sem funcionário), para a leitura nunca ir além da escrita.
     *
     * <p>As que contam e as desconsideradas vêm de consultas separadas: a leitura repetível impede
     * que um tratamento gravado entre elas faça a mesma marcação aparecer duas vezes.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<MarcacaoParaTratarDTO> marcacoesParaTratar(Usuario ator, String matricula) {
        exigirHabilitada();
        Funcionario funcionario =
                funcionarios
                        .findByMatricula(matriculaInformada(matricula))
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        exigirDeOutraPessoa(ator, funcionario);
        LocalDateTime inicio =
                LocalDate.now(relogio).minusDays(JanelaDeTratamento.DIAS).atStartOfDay();
        LocalDateTime fim = LocalDateTime.now(relogio);
        List<MarcacaoParaTratarDTO> itens = new ArrayList<>();
        efetivas.doFuncionario(funcionario.getId(), inicio, fim)
                .forEach(m -> itens.add(paraTratar(m, false, null)));
        efetivas.desconsideradasDoFuncionario(funcionario.getId(), inicio, fim)
                .forEach(d -> itens.add(paraTratar(d.marcacao(), true, d.motivo())));
        return itens.stream()
                .sorted(
                        java.util.Comparator.comparing(MarcacaoParaTratarDTO::horaMarcacao)
                                .reversed())
                .limit(MARCACOES_POR_CONSULTA)
                .toList();
    }

    private static MarcacaoParaTratarDTO paraTratar(
            Marcacao marcacao, boolean desconsiderada, String motivo) {
        boolean incluida = marcacao.incluida();
        Long id =
                incluida
                        ? ((TratamentoMarcacao) marcacao).getId()
                        : ((RegistroPonto) marcacao).getId();
        TipoMarcacao tipo = marcacao.getTipoMarcacao();
        return new MarcacaoParaTratarDTO(
                id,
                (incluida ? OrigemDaMarcacao.INCLUSAO : OrigemDaMarcacao.REGISTRO).name(),
                tipo.name(),
                tipo.getLabel(),
                marcacao.getHoraMarcacao().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                desconsiderada,
                motivo);
    }

    @Transactional
    public TratamentoResultadoDTO tratar(Usuario ator, TratamentoRequestDTO pedido) {
        exigirHabilitada();
        if (pedido == null) {
            throw new IllegalArgumentException("Informe o tratamento.");
        }
        // Primeiro o que não depende do banco: um pedido inválido não chega a segurar a linha.
        String motivo = motivoValido(pedido.motivo());
        List<Chave> chaves = chavesValidas(pedido);
        List<InclusaoDeMarcacaoServico.Nova> novas = novasValidas(pedido);
        exigirAlgumaMarcacao(chaves, novas);
        Funcionario funcionario = bloquear(pedido.matricula());
        exigirDeOutraPessoa(ator, funcionario);
        if (!novas.isEmpty()) {
            registroPontoServico.exigirCadastroCompleto(funcionario);
        }
        List<Alvo> alvos = chaves.stream().map(c -> alvo(funcionario, c)).toList();
        exigirDiasNaoPiorados(funcionario, alvos, novas);
        return gravar(ator, funcionario, alvos, novas, motivo);
    }

    private void exigirHabilitada() {
        if (!habilitada) {
            throw new AccessDeniedException(
                    "O tratamento de marcações não está habilitado neste ambiente.");
        }
    }

    private static String motivoValido(String motivo) {
        String texto = motivo == null ? "" : motivo.trim();
        int tamanho = TextoLivre.tamanho(texto);
        if (tamanho < MOTIVO_MINIMO
                || tamanho > MOTIVO_MAXIMO
                || !TextoLivre.temLetraOuDigito(texto)) {
            throw new IllegalArgumentException(
                    "Explique o motivo, com %d a %d caracteres."
                            .formatted(MOTIVO_MINIMO, MOTIVO_MAXIMO));
        }
        if (TextoLivre.temControle(texto)) {
            throw new IllegalArgumentException("O motivo tem caracteres inválidos.");
        }
        return texto;
    }

    private static List<Chave> chavesValidas(TratamentoRequestDTO pedido) {
        if (pedido.desconsiderar() == null || pedido.desconsiderar().isEmpty()) {
            return List.of();
        }
        if (pedido.desconsiderar().size() > ALVOS_POR_PEDIDO) {
            throw new IllegalArgumentException(
                    "No máximo %d marcações por pedido.".formatted(ALVOS_POR_PEDIDO));
        }
        List<Chave> chaves =
                pedido.desconsiderar().stream().map(TratamentoDeMarcacaoServico::chave).toList();
        if (new HashSet<>(chaves).size() != chaves.size()) {
            throw new IllegalArgumentException("Há marcações repetidas no pedido.");
        }
        return chaves;
    }

    /** Só incluir é válido; só desconsiderar também. Pedido vazio não faz nada. */
    private static void exigirAlgumaMarcacao(
            List<Chave> chaves, List<InclusaoDeMarcacaoServico.Nova> novas) {
        if (chaves.isEmpty() && novas.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma marcação.");
        }
    }

    private List<InclusaoDeMarcacaoServico.Nova> novasValidas(TratamentoRequestDTO pedido) {
        if (pedido.incluir() == null || pedido.incluir().isEmpty()) {
            return List.of();
        }
        return inclusao.novasValidas(pedido.incluir());
    }

    private static Chave chave(TratamentoRequestDTO.Alvo alvo) {
        if (alvo == null || alvo.id() == null || alvo.origem() == null) {
            throw new IllegalArgumentException("Marcação inválida.");
        }
        try {
            return new Chave(OrigemDaMarcacao.valueOf(alvo.origem()), alvo.id());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Origem da marcação inválida.");
        }
    }

    /** Bloqueia a linha: marcação, inclusão e tratamento do mesmo funcionário se enfileiram. */
    private Funcionario bloquear(String matricula) {
        return funcionarios
                .findByMatriculaParaMarcar(matriculaInformada(matricula))
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    private static String matriculaInformada(String matricula) {
        String informada = matricula == null ? "" : matricula.trim();
        if (TextoLivre.temControle(informada)) {
            throw new IllegalArgumentException("Funcionário não encontrado.");
        }
        return informada;
    }

    /**
     * Quem trata é uma pessoa do quadro, diferente do alvo: conta sem funcionário vinculado (como o
     * admin inicial) não trata, para a trilha sempre dizer quem foi (#204).
     */
    private static void exigirDeOutraPessoa(Usuario ator, Funcionario alvo) {
        if (ator.getFuncionario() == null) {
            throw new AccessDeniedException(
                    "Só conta vinculada a um funcionário pode tratar marcações.");
        }
        if (ator.getFuncionario().getId().equals(alvo.getId())) {
            throw new AccessDeniedException("Ninguém trata as próprias marcações.");
        }
    }

    /** A marcação tem de ser deste funcionário, estar na janela e ainda não desconsiderada. */
    private Alvo alvo(Funcionario funcionario, Chave chave) {
        boolean original = chave.origem() == OrigemDaMarcacao.REGISTRO;
        Marcacao marcacao =
                (original
                                ? registros.findById(chave.id()).map(Marcacao.class::cast)
                                : inclusoes.findById(chave.id()).map(Marcacao.class::cast))
                        .filter(m -> m.idDoFuncionario().equals(funcionario.getId()))
                        .orElseThrow(
                                () -> new IllegalArgumentException("Marcação não encontrada."));
        LocalDate limite = LocalDate.now(relogio).minusDays(JanelaDeTratamento.DIAS);
        if (marcacao.getHoraMarcacao().toLocalDate().isBefore(limite)) {
            throw new IllegalArgumentException(
                    "Só é possível tratar marcações dos últimos %d dias."
                            .formatted(JanelaDeTratamento.DIAS));
        }
        boolean jaDesconsiderada =
                original
                        ? desconsideracoes.existsByRegistroPontoId(chave.id())
                        : desconsideracoes.existsByTratamentoId(chave.id());
        if (jaDesconsiderada) {
            throw new IllegalArgumentException("Essa marcação já foi desconsiderada.");
        }
        return new Alvo(chave, marcacao);
    }

    /**
     * RN-07: nenhum dia afetado, tirando os alvos e pondo as novas, pode ficar com mais marcações
     * sem par do que tinha, nem repetir uma marcação que já existe.
     */
    private void exigirDiasNaoPiorados(
            Funcionario funcionario, List<Alvo> alvos, List<InclusaoDeMarcacaoServico.Nova> novas) {
        Map<LocalDate, List<Alvo>> alvosPorDia =
                alvos.stream()
                        .collect(
                                Collectors.groupingBy(
                                        a -> a.marcacao().getHoraMarcacao().toLocalDate(),
                                        TreeMap::new,
                                        Collectors.toList()));
        Map<LocalDate, List<InclusaoDeMarcacaoServico.Nova>> novasPorDia =
                novas.stream().collect(Collectors.groupingBy(n -> n.hora().toLocalDate()));
        Set<LocalDate> dias = new TreeSet<>(alvosPorDia.keySet());
        dias.addAll(novasPorDia.keySet());
        for (LocalDate dia : dias) {
            exigirDiaNaoPiorado(
                    funcionario,
                    dia,
                    alvosPorDia.getOrDefault(dia, List.of()),
                    novasPorDia.getOrDefault(dia, List.of()));
        }
    }

    private void exigirDiaNaoPiorado(
            Funcionario funcionario,
            LocalDate dia,
            List<Alvo> doDia,
            List<InclusaoDeMarcacaoServico.Nova> novasDoDia) {
        List<AnaliseDeMarcacoes.Marca> antes =
                efetivas
                        .doFuncionario(
                                funcionario.getId(), dia.atStartOfDay(), dia.atTime(LocalTime.MAX))
                        .stream()
                        .map(TratamentoDeMarcacaoServico::marca)
                        .toList();
        List<AnaliseDeMarcacoes.Marca> depois = new ArrayList<>(antes);
        // Marcas iguais (mesma hora e tipo) são intercambiáveis para a análise: sai uma por alvo.
        doDia.forEach(a -> depois.remove(marca(a.marcacao())));
        for (InclusaoDeMarcacaoServico.Nova nova : novasDoDia) {
            AnaliseDeMarcacoes.Marca marca = new AnaliseDeMarcacoes.Marca(nova.hora(), nova.tipo());
            // Contra o dia de antes: trocar uma marcação por outra igual não corrige nada.
            if (antes.contains(marca) || depois.contains(marca)) {
                throw new IllegalArgumentException(
                        "Já existe uma marcação igual em %s.".formatted(dia.format(FMT_DATA)));
            }
            depois.add(marca);
        }
        LocalDate referencia = referenciaDaAnalise(dia, antes);
        if (AnaliseDeMarcacoes.quantasSemPar(dia, referencia, depois)
                > AnaliseDeMarcacoes.quantasSemPar(dia, referencia, antes)) {
            throw new IllegalArgumentException(
                    ("Com essa mudança o dia %s ficaria incompleto: entrada e saída precisam"
                                    + " alternar.")
                            .formatted(dia.format(FMT_DATA)));
        }
    }

    /**
     * Hoje tolera a entrada aberta porque o expediente pode estar em curso. Com a saída final já
     * batida o dia está encerrado e vale a regra de dia fechado: tirar só a saída o deixaria
     * incompleto.
     */
    private LocalDate referenciaDaAnalise(LocalDate dia, List<AnaliseDeMarcacoes.Marca> antes) {
        LocalDate hoje = LocalDate.now(relogio);
        boolean encerrado = antes.stream().anyMatch(m -> m.tipo() == TipoMarcacao.SAIDA_FINAL);
        return dia.equals(hoje) && encerrado ? hoje.plusDays(1) : hoje;
    }

    private static AnaliseDeMarcacoes.Marca marca(Marcacao m) {
        return new AnaliseDeMarcacoes.Marca(m.getHoraMarcacao(), m.getTipoMarcacao());
    }

    private TratamentoResultadoDTO gravar(
            Usuario ator,
            Funcionario funcionario,
            List<Alvo> alvos,
            List<InclusaoDeMarcacaoServico.Nova> novas,
            String motivo) {
        UUID pedidoId = UUID.randomUUID();
        Instant registradaEm = Instant.now(relogio);
        List<TratamentoResultadoDTO.Desconsiderada> gravadas = new ArrayList<>();
        for (Alvo alvo : alvos) {
            DesconsideracaoMarcacao d =
                    desconsideracoes.save(
                            new DesconsideracaoMarcacao(
                                    funcionario,
                                    pedidoId,
                                    alvo.chave().origem(),
                                    alvo.chave().id(),
                                    motivo,
                                    registradaEm,
                                    ator));
            // Sem rastro não há tratamento (MANDATORY). O motivo fica só na tabela.
            trilha.registrar(
                    TipoEvento.MARCACAO_DESCONSIDERADA,
                    ator,
                    funcionario,
                    "desconsideracao=%d;pedido=%s;origem=%s;marcacao=%d;tipo=%s;hora=%s"
                            .formatted(
                                    d.getId(),
                                    pedidoId,
                                    alvo.chave().origem(),
                                    alvo.chave().id(),
                                    alvo.marcacao().getTipoMarcacao(),
                                    alvo.marcacao().getHoraMarcacao()));
            gravadas.add(
                    new TratamentoResultadoDTO.Desconsiderada(
                            alvo.chave().origem().name(),
                            alvo.chave().id(),
                            alvo.marcacao().getTipoMarcacao().name(),
                            alvo.marcacao().getHoraMarcacao()));
        }
        List<RegistroPontoDTO> incluidas =
                novas.isEmpty()
                        ? List.of()
                        : inclusao.gravarDoTratamento(ator, funcionario, novas, motivo, pedidoId);
        return new TratamentoResultadoDTO(pedidoId, gravadas, incluidas);
    }

    private record Chave(OrigemDaMarcacao origem, Long id) {}

    private record Alvo(Chave chave, Marcacao marcacao) {}
}
