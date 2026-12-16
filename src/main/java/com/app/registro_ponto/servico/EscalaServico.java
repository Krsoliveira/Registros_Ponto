package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.EscalaDTO;
import com.app.registro_ponto.modelo.Escala;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.EscalaRepositorio;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cadastro das escalas do RH, por estabelecimento. Quem declara o período só lê as ativas. */
@Service
public class EscalaServico {

    static final int NOME_MAXIMO = 80;

    /**
     * Teto de escalas ativas por estabelecimento: a lista não é paginada, então o cadastro não a
     * deixa crescer sem fim.
     */
    public static final int LIMITE_DE_ESCALAS_ATIVAS = 200;

    private static final Logger LOG = LoggerFactory.getLogger(EscalaServico.class);
    private static final String NOME_REPETIDO = "Já existe uma escala ativa com esse nome.";
    private static final String RECURSO_DE_CADASTRO = "FUNCIONARIO_CRUD";

    private final EscalaRepositorio escalas;
    private final EstabelecimentoRepositorio estabelecimentos;
    private final PermissaoServico permissoes;
    private final TrilhaServico trilha;

    public EscalaServico(
            EscalaRepositorio escalas,
            EstabelecimentoRepositorio estabelecimentos,
            PermissaoServico permissoes,
            TrilhaServico trilha) {
        this.escalas = escalas;
        this.estabelecimentos = estabelecimentos;
        this.permissoes = permissoes;
        this.trilha = trilha;
    }

    /**
     * Quem gerencia escalas (e o auditor, que só lê) vê as de qualquer estabelecimento; os demais,
     * só as do próprio. Autorização por objeto: o estabelecimento vem do pedido e não é confiável.
     */
    @Transactional(readOnly = true)
    public List<EscalaDTO> listarAtivas(Usuario ator, Long estabelecimentoId) {
        if (estabelecimentoId == null) {
            throw new IllegalArgumentException("Informe o estabelecimento.");
        }
        if (!estabelecimentos.existsById(estabelecimentoId)) {
            throw new IllegalArgumentException("Estabelecimento não encontrado.");
        }
        exigirQuePodeVer(ator, estabelecimentoId);
        return escalas.findByEstabelecimentoIdAndAtivaTrueOrderByNomeAsc(estabelecimentoId).stream()
                .map(EscalaDTO::de)
                .toList();
    }

    @Transactional
    public EscalaDTO criar(Usuario ator, EscalaDTO pedido) {
        Horarios horarios = horariosValidos(pedido);
        String nome = nomeValido(pedido);
        Long estabelecimentoId = estabelecimentoAtivo(pedido.estabelecimentoId()).getId();
        exigirEspacoParaMaisUma(estabelecimentoId);
        if (escalas.existsByEstabelecimentoIdAndNomeIgnoreCaseAndAtivaTrue(
                estabelecimentoId, nome)) {
            throw new IllegalArgumentException(NOME_REPETIDO);
        }
        Escala escala =
                gravarSemNomeRepetido(() ->
                        escalas.saveAndFlush(
                                new Escala(
                                        estabelecimentoId,
                                        nome,
                                        horarios.entrada(),
                                        horarios.saidaIntervalo(),
                                        horarios.retornoIntervalo(),
                                        horarios.saidaFinal())));
        // Sem rastro não há escala: a trilha entra na mesma transação (MANDATORY).
        trilha.registrar(
                TipoEvento.ESCALA_CRIADA,
                ator,
                null,
                "escala=%d;estabelecimento=%d;%s"
                        .formatted(escala.getId(), estabelecimentoId, descrever(escala)));
        return EscalaDTO.de(escala);
    }

    /** O estabelecimento da escala não muda: o que vier dele no pedido é ignorado. */
    @Transactional
    public EscalaDTO atualizar(Usuario ator, Long id, EscalaDTO pedido) {
        Escala escala = ativaParaAlterar(id);
        Horarios horarios = horariosValidos(pedido);
        String nome = nomeValido(pedido);
        if (escalas.existsByEstabelecimentoIdAndNomeIgnoreCaseAndAtivaTrueAndIdNot(
                escala.getEstabelecimentoId(), nome, id)) {
            throw new IllegalArgumentException(NOME_REPETIDO);
        }
        String antes = descrever(escala);
        escala.setNome(nome);
        escala.setEntrada(horarios.entrada());
        escala.setSaidaIntervalo(horarios.saidaIntervalo());
        escala.setRetornoIntervalo(horarios.retornoIntervalo());
        escala.setSaidaFinal(horarios.saidaFinal());
        gravarSemNomeRepetido(() -> {
            escalas.flush();
            return escala;
        });
        trilha.registrar(
                TipoEvento.ESCALA_ATUALIZADA,
                ator,
                null,
                "escala=%d;estabelecimento=%d;antes=%s;depois=%s"
                        .formatted(id, escala.getEstabelecimentoId(), antes, descrever(escala)));
        return EscalaDTO.de(escala);
    }

    @Transactional
    public void desativar(Usuario ator, Long id) {
        Escala escala = ativaParaAlterar(id);
        escala.setAtiva(false);
        trilha.registrar(
                TipoEvento.ESCALA_DESATIVADA,
                ator,
                null,
                "escala=%d;estabelecimento=%d;%s"
                        .formatted(id, escala.getEstabelecimentoId(), descrever(escala)));
    }

    /**
     * A checagem de nome repetido não é atômica: duas requisições simultâneas passam por ela e a
     * segunda cai no índice único. Isso é erro de negócio (400), não de sistema (500).
     */
    private Escala gravarSemNomeRepetido(Supplier<Escala> gravacao) {
        try {
            return gravacao.get();
        } catch (DataIntegrityViolationException e) {
            LOG.warn("Escala recusada: outra escala ativa já tem esse nome");
            throw new IllegalArgumentException(NOME_REPETIDO);
        }
    }

    private void exigirEspacoParaMaisUma(Long estabelecimentoId) {
        if (escalas.countByEstabelecimentoIdAndAtivaTrue(estabelecimentoId)
                >= LIMITE_DE_ESCALAS_ATIVAS) {
            throw new IllegalArgumentException(
                    "Limite de %d escalas ativas no estabelecimento atingido. Desative uma antes de criar outra."
                            .formatted(LIMITE_DE_ESCALAS_ATIVAS));
        }
    }

    private Estabelecimento estabelecimentoAtivo(Long estabelecimentoId) {
        if (estabelecimentoId == null) {
            throw new IllegalArgumentException("Informe o estabelecimento da escala.");
        }
        Estabelecimento estabelecimento =
                estabelecimentos
                        .findById(estabelecimentoId)
                        .orElseThrow(() ->
                                new IllegalArgumentException("Estabelecimento não encontrado."));
        if (!estabelecimento.isAtivo()) {
            throw new IllegalArgumentException("Estabelecimento inativo.");
        }
        return estabelecimento;
    }

    private void exigirQuePodeVer(Usuario ator, Long estabelecimentoId) {
        if (permissoes.temRecurso(RECURSO_DE_CADASTRO)
                || ator.getPerfil() == Usuario.Perfil.AUDITOR) {
            return;
        }
        Long proprio =
                ator.getFuncionario() == null || ator.getFuncionario().getEstabelecimento() == null
                        ? null
                        : ator.getFuncionario().getEstabelecimento().getId();
        if (!Objects.equals(proprio, estabelecimentoId)) {
            throw new AccessDeniedException("Acesso negado.");
        }
    }

    /** Nome e os quatro horários, o que a trilha precisa para dizer o que foi gravado. */
    private static String descrever(Escala escala) {
        return "%s (%s-%s-%s-%s)"
                .formatted(
                        escala.getNome(),
                        escala.getEntrada(),
                        escala.getSaidaIntervalo(),
                        escala.getRetornoIntervalo(),
                        escala.getSaidaFinal());
    }

    private Escala ativaParaAlterar(Long id) {
        return escalas.findAtivaParaAlterar(id)
                .orElseThrow(() -> new IllegalArgumentException("Escala não encontrada."));
    }

    private static String nomeValido(EscalaDTO pedido) {
        String nome = pedido == null || pedido.nome() == null ? "" : pedido.nome().trim();
        if (nome.isEmpty()) {
            throw new IllegalArgumentException("Informe o nome da escala.");
        }
        if (nome.length() > NOME_MAXIMO) {
            throw new IllegalArgumentException(
                    "O nome da escala tem no máximo %d caracteres.".formatted(NOME_MAXIMO));
        }
        // O nome vai para a trilha imutável: quebra de linha ali embaralharia o registro.
        if (nome.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(
                    "O nome da escala não pode ter caracteres de controle.");
        }
        return nome;
    }

    /**
     * Horários em minutos cheios: a escala não guarda segundos, e a trilha diz o que o banco tem.
     */
    private static Horarios horariosValidos(EscalaDTO pedido) {
        if (pedido == null
                || pedido.entrada() == null
                || pedido.saidaIntervalo() == null
                || pedido.retornoIntervalo() == null
                || pedido.saidaFinal() == null) {
            throw new IllegalArgumentException("Informe os quatro horários da escala.");
        }
        Horarios horarios =
                new Horarios(
                        emMinutos(pedido.entrada()),
                        emMinutos(pedido.saidaIntervalo()),
                        emMinutos(pedido.retornoIntervalo()),
                        emMinutos(pedido.saidaFinal()));
        if (!(horarios.entrada().isBefore(horarios.saidaIntervalo())
                && horarios.saidaIntervalo().isBefore(horarios.retornoIntervalo())
                && horarios.retornoIntervalo().isBefore(horarios.saidaFinal()))) {
            throw new IllegalArgumentException(
                    "Os horários precisam estar em ordem: entrada, saída para intervalo, retorno e saída.");
        }
        return horarios;
    }

    private static LocalTime emMinutos(LocalTime horario) {
        return horario.truncatedTo(ChronoUnit.MINUTES);
    }

    private record Horarios(
            LocalTime entrada,
            LocalTime saidaIntervalo,
            LocalTime retornoIntervalo,
            LocalTime saidaFinal) {}
}
