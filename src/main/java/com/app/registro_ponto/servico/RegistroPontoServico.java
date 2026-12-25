package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.AnaliseDeMarcacoes;
import com.app.registro_ponto.dominio.CalculoDaJornada;
import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.HashMarcacao;
import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dominio.LimiteDoDia;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dto.BaterPontoRequestDTO;
import com.app.registro_ponto.dto.FeriadoNoPeriodoDTO;
import com.app.registro_ponto.dto.PendenciaDeMarcacaoDTO;
import com.app.registro_ponto.dto.RegistroPontoDTO;
import com.app.registro_ponto.dto.ResumoDTO;
import com.app.registro_ponto.dto.TiposDisponiveisDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import com.app.registro_ponto.modelo.TratamentoMarcacao;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistroPontoServico {

    private static final DateTimeFormatter FMT_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final FuncionarioRepositorio funcionarioRepositorio;
    private final RegistroPontoRepositorio registroPontoRepositorio;
    private final EstabelecimentoRepositorio estabelecimentoRepositorio;
    private final Clock relogio;
    private final EntityManager entityManager;
    private final MarcacoesEfetivas marcacoesEfetivas;
    private final JornadaServico jornadaServico;

    public RegistroPontoServico(
            FuncionarioRepositorio funcionarioRepositorio,
            RegistroPontoRepositorio registroPontoRepositorio,
            EstabelecimentoRepositorio estabelecimentoRepositorio,
            Clock relogio,
            EntityManager entityManager,
            MarcacoesEfetivas marcacoesEfetivas,
            JornadaServico jornadaServico) {
        this.funcionarioRepositorio = funcionarioRepositorio;
        this.registroPontoRepositorio = registroPontoRepositorio;
        this.estabelecimentoRepositorio = estabelecimentoRepositorio;
        this.relogio = relogio;
        this.entityManager = entityManager;
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.jornadaServico = jornadaServico;
    }

    // ── TIPOS DISPONÍVEIS ──────────────────────────────────────

    @Transactional(readOnly = true)
    public TiposDisponiveisDTO getTiposDisponiveis(String matricula) {
        Funcionario f = buscarFuncionario(matricula);
        TiposDisponiveisDTO dto = tiposDoDia(f);
        jornadaServico
                .feriasAte(f.getId(), LocalDate.now(relogio))
                .ifPresent(ate -> {
                    dto.setFeriasAte(ate);
                    dto.setTipos(List.of());
                });
        Optional<String> pendencia = pendenciaDoCadastro(f);
        dto.setCadastroCompleto(pendencia.isEmpty());
        dto.setPendenciaDoCadastro(pendencia.orElse(null));
        dto.setEstabelecimentoId(
                f.getEstabelecimento() == null ? null : f.getEstabelecimento().getId());
        return dto;
    }

    private TiposDisponiveisDTO tiposDoDia(Funcionario f) {
        // Originais e inclusões: a entrada esquecida de hoje precisa abrir o intervalo.
        List<Marcacao> hoje = marcacoesDeHoje(f.getId());

        TiposDisponiveisDTO dto = new TiposDisponiveisDTO();

        if (hoje.isEmpty()) {
            dto.setDentroDoTrabalho(false);
            dto.setTurnoEncerrado(false);
            dto.setTipos(
                    List.of(
                            new TiposDisponiveisDTO.TipoDisponivel(
                                    TipoMarcacao.ENTRADA.name(),
                                    TipoMarcacao.ENTRADA.getLabel(),
                                    "green")));
            return dto;
        }

        TipoMarcacao ultima = hoje.get(hoje.size() - 1).getTipoMarcacao();
        boolean usouIntervalo =
                hoje.stream().anyMatch(p -> p.getTipoMarcacao() == TipoMarcacao.SAIDA_INTERVALO);
        boolean usouIntermediaria =
                hoje.stream()
                        .anyMatch(p -> p.getTipoMarcacao() == TipoMarcacao.SAIDA_INTERMEDIARIA);
        boolean encerrado =
                hoje.stream().anyMatch(p -> p.getTipoMarcacao() == TipoMarcacao.SAIDA_FINAL);

        dto.setDentroDoTrabalho(ultima.isEntrada());
        dto.setTurnoEncerrado(encerrado);

        if (encerrado) {
            dto.setTipos(List.of());
            return dto;
        }

        List<TiposDisponiveisDTO.TipoDisponivel> tipos = new ArrayList<>();

        if (ultima == TipoMarcacao.SAIDA_INTERVALO) {
            tipos.add(
                    new TiposDisponiveisDTO.TipoDisponivel(
                            TipoMarcacao.RETORNO_INTERVALO.name(),
                            TipoMarcacao.RETORNO_INTERVALO.getLabel(),
                            "blue"));
        } else if (ultima == TipoMarcacao.SAIDA_INTERMEDIARIA) {
            tipos.add(
                    new TiposDisponiveisDTO.TipoDisponivel(
                            TipoMarcacao.RETORNO_INTERMEDIARIO.name(),
                            TipoMarcacao.RETORNO_INTERMEDIARIO.getLabel(),
                            "blue"));
        } else {
            // Está dentro — quais saídas estão disponíveis?
            if (!usouIntervalo) {
                tipos.add(
                        new TiposDisponiveisDTO.TipoDisponivel(
                                TipoMarcacao.SAIDA_INTERVALO.name(),
                                TipoMarcacao.SAIDA_INTERVALO.getLabel(),
                                "orange"));
            }
            if (!usouIntermediaria) {
                tipos.add(
                        new TiposDisponiveisDTO.TipoDisponivel(
                                TipoMarcacao.SAIDA_INTERMEDIARIA.name(),
                                TipoMarcacao.SAIDA_INTERMEDIARIA.getLabel(),
                                "orange"));
            }
            tipos.add(
                    new TiposDisponiveisDTO.TipoDisponivel(
                            TipoMarcacao.SAIDA_FINAL.name(),
                            TipoMarcacao.SAIDA_FINAL.getLabel(),
                            "red"));
        }

        dto.setTipos(tipos);
        return dto;
    }

    // ── BATER PONTO ────────────────────────────────────────────

    @Transactional
    public String baterPonto(String matricula, BaterPontoRequestDTO req) {
        Funcionario f = buscarFuncionarioBloqueado(matricula);
        exigirCadastroCompleto(f);
        if (jornadaServico.feriasAte(f.getId(), LocalDate.now(relogio)).isPresent()) {
            throw new IllegalArgumentException(
                    "Marcação indisponível durante as férias. Procure o RH.");
        }
        TiposDisponiveisDTO disponiveis = getTiposDisponiveis(matricula);

        TipoMarcacao tipo;
        try {
            tipo = TipoMarcacao.valueOf(req.getTipoMarcacao());
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Tipo de marcação inválido: " + req.getTipoMarcacao());
        }

        boolean tipoPermitido =
                disponiveis.getTipos().stream().anyMatch(t -> t.getTipo().equals(tipo.name()));
        if (!tipoPermitido) {
            throw new IllegalArgumentException(
                    "Marcação '" + tipo.getLabel() + "' não permitida neste momento.");
        }

        Instant instanteMarcacao = HashMarcacao.emMicrossegundos(relogio.instant());
        Estabelecimento estabelecimento = bloquearEstabelecimento(f);
        RegistroPonto registro = montarRegistro(f, estabelecimento, tipo, req, instanteMarcacao);
        registroPontoRepositorio.save(registro);
        estabelecimento.avancarCadeia(registro.getNsr(), registro.getHash());

        return tipo.getLabel()
                + " registrada para "
                + f.getNome()
                + " às "
                + registro.getHoraMarcacao().format(FMT_HORA)
                + (req.getNomeLocal() != null && !req.getNomeLocal().isBlank()
                        ? " — " + req.getNomeLocal()
                        : "")
                + (LimiteDoDia.passou(registro.getHoraMarcacao())
                        ? ". Atenção: depois das 23:30 a marcação fica sinalizada no relatório."
                        : "");
    }

    // ── LISTAGEM ───────────────────────────────────────────────

    /** Uma página do histórico do funcionário, da mais recente para a mais antiga. */
    public Page<RegistroPontoDTO> listarRegistros(String matricula, int pagina, int tamanho) {
        Funcionario f = buscarFuncionario(matricula);
        Page<RegistroPonto> encontradas =
                registroPontoRepositorio.findByFuncionarioId(
                        f.getId(),
                        PaginacaoDaApi.pedido(
                                pagina, tamanho, Sort.by("horaMarcacao", "id").descending()));
        Map<Long, String> motivos =
                marcacoesEfetivas.motivosDeRegistros(
                        encontradas.getContent().stream().map(RegistroPonto::getId).toList());
        return encontradas.map(r -> paraDTO(r, false).desconsiderada(motivos.get(r.getId())));
    }

    // ── MARCAÇÕES INCOMPLETAS ──────────────────────────────────

    /**
     * Marcações que ficaram sem par nos últimos {@value JanelaDeTratamento#DIAS} dias, sem contar
     * hoje, olhando as originais e as incluídas (incluir a que faltava resolve a pendência). Só
     * avisa: a marcação do dia nunca é bloqueada por causa de pendência anterior.
     */
    @Transactional(readOnly = true)
    public List<PendenciaDeMarcacaoDTO> pendenciasDeMarcacao(String matricula) {
        Funcionario f = buscarFuncionario(matricula);
        LocalDate hoje = LocalDate.now(relogio);
        List<Marcacao> marcacoes =
                marcacoesEfetivas.doFuncionario(
                        f.getId(),
                        hoje.minusDays(JanelaDeTratamento.DIAS).atStartOfDay(),
                        hoje.atStartOfDay());
        return pendenciasDe(marcacoes, hoje);
    }

    List<PendenciaDeMarcacaoDTO> pendenciasDe(List<? extends Marcacao> marcacoes, LocalDate hoje) {
        List<AnaliseDeMarcacoes.Marca> marcas =
                marcacoes.stream()
                        .map(m ->
                                new AnaliseDeMarcacoes.Marca(
                                        m.getHoraMarcacao(), m.getTipoMarcacao()))
                        .toList();
        return AnaliseDeMarcacoes.pendenciasDosDiasFechados(marcas, hoje).stream()
                .map(this::paraDTO)
                .toList();
    }

    private PendenciaDeMarcacaoDTO paraDTO(AnaliseDeMarcacoes.Pendencia p) {
        String falta =
                p.tipo() == AnaliseDeMarcacoes.Tipo.ENTRADA_SEM_SAIDA ? "a saída" : "a entrada";
        String hora = p.hora().format(FMT_HORA);
        return new PendenciaDeMarcacaoDTO(
                p.dia().toString(),
                p.tipo().name(),
                hora,
                p.marcacao().getLabel(),
                "%s às %s ficou sem %s correspondente."
                        .formatted(p.marcacao().getLabel(), hora, falta));
    }

    // ── RESUMO ─────────────────────────────────────────────────

    public ResumoDTO gerarResumo(
            String matricula, LocalDateTime inicio, LocalDateTime fim, double saldoBancoHoras) {
        return gerarResumo(matricula, inicio, fim, saldoBancoHoras, false);
    }

    /**
     * Resumo do período. Com {@code ocultarLocalizacao} (administrador consultando outra pessoa) as
     * marcações saem sem coordenada e marcadas como restritas.
     */
    public ResumoDTO gerarResumo(
            String matricula,
            LocalDateTime inicio,
            LocalDateTime fim,
            double saldoBancoHoras,
            boolean ocultarLocalizacao) {
        Funcionario f = buscarFuncionario(matricula);
        // Originais e incluídas, da mais recente para a mais antiga (a ordem da tela).
        List<Marcacao> registros =
                new ArrayList<>(marcacoesEfetivas.doFuncionario(f.getId(), inicio, fim));
        java.util.Collections.reverse(registros);

        double totalHoras = calcularTotalHoras(registros);
        // O esperado do período, dia a dia, com a carga vigente em cada dia (#147): a mesma regra
        // do
        // banco de horas.
        List<Vigencia> vigencias = jornadaServico.vigenciasDe(f);
        // Fim exatamente à meia-noite não inclui nada daquele dia: o último dia é o anterior.
        LocalDate ultimoDia =
                fim.toLocalTime().equals(LocalTime.MIDNIGHT) && fim.isAfter(inicio)
                        ? fim.toLocalDate().minusDays(1)
                        : fim.toLocalDate();
        double esperado =
                jornadaServico.horasEsperadas(
                        vigencias,
                        inicio.toLocalDate(),
                        ultimoDia,
                        jornadaServico.diasDe(f, inicio.toLocalDate(), ultimoDia));
        double horasExtras = Math.max(0, Math.round((totalHoras - esperado) * 100.0) / 100.0);

        ResumoDTO resumo =
                new ResumoDTO(
                        f.getNome(),
                        f.getTurno(),
                        CalculoDaJornada.cargaEm(vigencias, fim.toLocalDate()),
                        totalHoras,
                        horasExtras,
                        saldoBancoHoras,
                        paraDTOsParaExibir(
                                registros,
                                marcacoesEfetivas.desconsideradasDoFuncionario(
                                        f.getId(), inicio, fim),
                                ocultarLocalizacao));
        // O total acima não conta o trecho sem par: o resumo diz quais são, em vez de omitir.
        resumo.setPendencias(pendenciasDe(registros, LocalDate.now(relogio)));
        resumo.setFeriados(
                feriadosDe(
                        jornadaServico.feriadosDoPeriodo(f, inicio.toLocalDate(), ultimoDia),
                        registros));
        return resumo;
    }

    /**
     * Feriados e facultativos do período, com o aviso de trabalho em feriado (#148). Só sinaliza: o
     * adicional por trabalho em feriado não é calculado pelo sistema.
     */
    private static List<FeriadoNoPeriodoDTO> feriadosDe(
            List<CalendarioServico.DataDoCalendario> datas, List<Marcacao> registros) {
        java.util.Set<LocalDate> diasComMarcacao =
                registros.stream()
                        .map(m -> m.getHoraMarcacao().toLocalDate())
                        .collect(Collectors.toSet());
        return datas.stream()
                .map(d -> {
                    boolean trabalhado = diasComMarcacao.contains(d.data());
                    return new FeriadoNoPeriodoDTO(
                            d.data().toString(),
                            d.nome(),
                            d.tipo().name(),
                            trabalhado,
                            mensagemDoFeriado(d, trabalhado));
                })
                .toList();
    }

    private static String mensagemDoFeriado(
            CalendarioServico.DataDoCalendario d, boolean trabalhado) {
        if (d.tipo() == CalendarioNacional.Tipo.FACULTATIVO) {
            return "Ponto facultativo: "
                    + d.nome()
                    + ". As horas esperadas do dia continuam; a folga depende da empresa.";
        }
        return trabalhado
                ? "Feriado: "
                        + d.nome()
                        + ". Houve trabalho neste dia: as horas entram no saldo, mas o adicional"
                        + " por feriado não é calculado pelo sistema."
                : "Feriado: " + d.nome() + ". Sem horas esperadas neste dia.";
    }

    // ── CÁLCULO DE HORAS ───────────────────────────────────────

    public double calcularTotalHoras(List<? extends Marcacao> marcacoes) {
        Map<LocalDate, List<Marcacao>> porDia =
                marcacoes.stream()
                        .collect(Collectors.groupingBy(p -> p.getHoraMarcacao().toLocalDate()));
        double total = porDia.values().stream().mapToDouble(this::calcularHorasDia).sum();
        return Math.round(total * 100.0) / 100.0;
    }

    public double calcularHorasDia(List<? extends Marcacao> marcacoesDoDia) {
        List<Marcacao> emOrdem = new ArrayList<>(marcacoesDoDia);
        emOrdem.sort(Comparator.comparing(Marcacao::getHoraMarcacao));
        double totalMinutos = 0;
        LocalDateTime entryTime = null;

        for (Marcacao p : emOrdem) {
            if (p.getTipoMarcacao().isEntrada()) {
                entryTime = p.getHoraMarcacao();
            } else if (p.getTipoMarcacao().isSaida() && entryTime != null) {
                totalMinutos += Duration.between(entryTime, p.getHoraMarcacao()).toMinutes();
                entryTime = null;
            }
        }
        return Math.round((totalMinutos / 60.0) * 100.0) / 100.0;
    }

    // ── HELPERS ────────────────────────────────────────────────

    private List<Marcacao> marcacoesDeHoje(Long funcionarioId) {
        LocalDateTime inicioDia = LocalDate.now(relogio).atStartOfDay();
        LocalDateTime fimDia = inicioDia.plusDays(1);
        return marcacoesEfetivas.doFuncionario(funcionarioId, inicioDia, fimDia);
    }

    /**
     * Marcar identifica o trabalhador (CPF) e o empregador (estabelecimento): sem isso não há
     * registro válido.
     */
    void exigirCadastroCompleto(Funcionario f) {
        pendenciaDoCadastro(f)
                .ifPresent(motivo -> {
                    throw new IllegalArgumentException(motivo);
                });
    }

    /** O que falta para o funcionário poder marcar ponto; vazio se o cadastro está completo. */
    private Optional<String> pendenciaDoCadastro(Funcionario f) {
        if (f.getCpf() == null) {
            return Optional.of("Cadastro incompleto: o funcionário não tem CPF.");
        }
        if (f.getEstabelecimento() == null || !f.getEstabelecimento().isAtivo()) {
            return Optional.of(
                    "Cadastro incompleto: o funcionário não está vinculado a um estabelecimento"
                            + " ativo.");
        }
        return Optional.empty();
    }

    /**
     * Bloqueia o estabelecimento (depois do funcionário, sempre nessa ordem): é o que serializa o
     * NSR.
     */
    private Estabelecimento bloquearEstabelecimento(Funcionario f) {
        Estabelecimento estabelecimento =
                estabelecimentoRepositorio
                        .findByIdParaMarcar(f.getEstabelecimento().getId())
                        .orElseThrow(() ->
                                new IllegalArgumentException("Estabelecimento não encontrado."));
        // O SELECT ... FOR UPDATE devolve a instância que a sessão já carregou (ao checar se o
        // estabelecimento está ativo) SEM atualizar o estado com a linha bloqueada: o contador
        // viria
        // velho e duas marcações calculariam o mesmo NSR. Recarregar, já com a linha bloqueada,
        // garante o contador e o último hash atuais.
        entityManager.refresh(estabelecimento);
        return estabelecimento;
    }

    private RegistroPonto montarRegistro(
            Funcionario f,
            Estabelecimento estabelecimento,
            TipoMarcacao tipo,
            BaterPontoRequestDTO req,
            Instant instanteMarcacao) {
        ZoneId zona = relogio.getZone();
        int fusoMinutos = zona.getRules().getOffset(instanteMarcacao).getTotalSeconds() / 60;
        long nsr = estabelecimento.getNsrAtual() + 1;
        Instant instanteGravacao = HashMarcacao.emMicrossegundos(relogio.instant());
        if (instanteGravacao.isBefore(instanteMarcacao)) {
            instanteGravacao = instanteMarcacao;
        }
        String hashAnterior = estabelecimento.getUltimoHash();
        String hash =
                HashMarcacao.calcular(
                        new HashMarcacao.Dados(
                                nsr,
                                f.getCpf(),
                                instanteMarcacao,
                                fusoMinutos,
                                instanteGravacao,
                                tipo.name(),
                                estabelecimento.getDocumento(),
                                hashAnterior));
        RegistroPonto registro =
                new RegistroPonto(
                        f,
                        LocalDateTime.ofInstant(instanteMarcacao, zona),
                        tipo,
                        req.getNomeLocal(),
                        req.getLatitude(),
                        req.getLongitude());
        registro.setNsr(nsr);
        registro.setEstabelecimento(estabelecimento);
        registro.setCpf(f.getCpf());
        registro.setInstanteMarcacao(instanteMarcacao);
        registro.setInstanteGravacao(instanteGravacao);
        registro.setFusoMinutos((short) fusoMinutos);
        registro.setHash(hash);
        registro.setHashAnterior(hashAnterior);
        registro.setVersaoHash((short) HashMarcacao.VERSAO);
        registro.setOrigem(RegistroPonto.Origem.NOVA);
        return registro;
    }

    /** Segura a linha do funcionário até o fim da transação: uma marcação por vez. */
    private Funcionario buscarFuncionarioBloqueado(String matricula) {
        return funcionarioRepositorio
                .findByMatriculaParaMarcar(matricula)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    private Funcionario buscarFuncionario(String matricula) {
        return funcionarioRepositorio
                .findByMatricula(matricula)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    public List<RegistroPontoDTO> toDTO(List<RegistroPonto> lista) {
        return lista.stream().map(r -> paraDTO(r, false)).collect(Collectors.toList());
    }

    /** Sem a coordenada e marcado como restrito, sem revelar se havia coordenada. */
    public List<RegistroPontoDTO> toDTOSemLocalizacao(List<RegistroPonto> lista) {
        return lista.stream().map(r -> paraDTO(r, true)).collect(Collectors.toList());
    }

    /**
     * A lista do período, com as marcações originais e as incluídas (estas sempre identificadas).
     */
    private List<RegistroPontoDTO> paraDTOs(List<Marcacao> marcacoes, boolean ocultarLocalizacao) {
        return marcacoes.stream()
                .map(m -> paraDTO(m, ocultarLocalizacao))
                .collect(Collectors.toList());
    }

    private RegistroPontoDTO paraDTO(Marcacao m, boolean ocultarLocalizacao) {
        return m instanceof TratamentoMarcacao t
                ? paraDTO(t)
                : paraDTO((RegistroPonto) m, ocultarLocalizacao);
    }

    /**
     * A lista que o relatório mostra: as que contam e, no meio delas, as que o RH desconsiderou,
     * marcadas e com o motivo. Só exibição: o total, as pendências e o banco usam apenas as que
     * contam. Da mais recente para a mais antiga; na mesma hora, a incluída vem antes da original.
     */
    private List<RegistroPontoDTO> paraDTOsParaExibir(
            List<Marcacao> efetivas,
            List<MarcacoesEfetivas.Desconsiderada> desconsideradas,
            boolean ocultarLocalizacao) {
        return paraDTOsParaExibir(efetivas, desconsideradas, ocultarLocalizacao, Integer.MAX_VALUE);
    }

    /** As {@code limite} mais recentes do que o funcionário vê no histórico do painel. */
    public List<RegistroPontoDTO> recentesParaExibir(
            List<Marcacao> efetivas,
            List<MarcacoesEfetivas.Desconsiderada> desconsideradas,
            int limite) {
        return paraDTOsParaExibir(efetivas, desconsideradas, false, limite);
    }

    private List<RegistroPontoDTO> paraDTOsParaExibir(
            List<Marcacao> efetivas,
            List<MarcacoesEfetivas.Desconsiderada> desconsideradas,
            boolean ocultarLocalizacao,
            int limite) {
        record Item(Marcacao marcacao, String motivo) {}
        List<Item> itens = new ArrayList<>();
        efetivas.forEach(m -> itens.add(new Item(m, null)));
        desconsideradas.forEach(d -> itens.add(new Item(d.marcacao(), d.motivo())));
        itens.sort(
                Comparator.comparing((Item i) -> i.marcacao().getHoraMarcacao())
                        .thenComparing(i -> i.marcacao().incluida())
                        .reversed());
        return itens.stream()
                .limit(limite)
                .map(i -> paraDTO(i.marcacao(), ocultarLocalizacao).desconsiderada(i.motivo()))
                .collect(Collectors.toList());
    }

    /** A inclusão: sem coordenada nem NSR, com a justificativa e a marca de incluída. */
    RegistroPontoDTO paraDTO(TratamentoMarcacao t) {
        RegistroPontoDTO dto =
                new RegistroPontoDTO(
                        t.getId(),
                        t.getHoraMarcacao().format(FMT_DATA),
                        t.getHoraMarcacao().format(FMT_HORA),
                        t.getTipoMarcacao().name(),
                        t.getTipoMarcacao().getLabel(),
                        null,
                        null,
                        null);
        dto.setIncluida(true);
        dto.setAposLimiteDoDia(LimiteDoDia.passou(t.getHoraMarcacao()));
        dto.setJustificativa(t.getJustificativa());
        ZoneOffset deslocamento = ZoneOffset.ofTotalSeconds(t.getFusoMinutos() * 60);
        dto.setInstanteMarcacao(t.getInstanteDeclarado().atOffset(deslocamento).toString());
        dto.setInstanteGravacao(t.getInstanteRegistro().atOffset(deslocamento).toString());
        return dto;
    }

    private RegistroPontoDTO paraDTO(RegistroPonto r, boolean ocultarLocalizacao) {
        RegistroPontoDTO dto =
                new RegistroPontoDTO(
                        r.getId(),
                        r.getHoraMarcacao().format(FMT_DATA),
                        r.getHoraMarcacao().format(FMT_HORA),
                        r.getTipoMarcacao().name(),
                        r.getTipoMarcacao().getLabel(),
                        r.getNomeLocal(),
                        ocultarLocalizacao ? null : r.getLatitude(),
                        ocultarLocalizacao ? null : r.getLongitude());
        dto.setLocalizacaoRestrita(ocultarLocalizacao);
        dto.setAposLimiteDoDia(LimiteDoDia.passou(r.getHoraMarcacao()));
        dto.setNsr(r.getNsr());
        if (r.getInstanteMarcacao() != null && r.getFusoMinutos() != null) {
            ZoneOffset deslocamento = ZoneOffset.ofTotalSeconds(r.getFusoMinutos() * 60);
            dto.setInstanteMarcacao(r.getInstanteMarcacao().atOffset(deslocamento).toString());
            if (r.getInstanteGravacao() != null) {
                dto.setInstanteGravacao(r.getInstanteGravacao().atOffset(deslocamento).toString());
            }
        }
        return dto;
    }
}
