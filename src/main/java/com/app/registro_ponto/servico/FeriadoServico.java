package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalendarioNacional;
import com.app.registro_ponto.dominio.CalendarioNacional.Tipo;
import com.app.registro_ponto.dto.FeriadoCadastroDTO;
import com.app.registro_ponto.dto.FeriadoDTO;
import com.app.registro_ponto.modelo.Feriado;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Feriados cadastrados por estabelecimento (#148): só o administrador inclui e remove. */
@Service
public class FeriadoServico {

    private static final Logger LOG = LoggerFactory.getLogger(FeriadoServico.class);

    static final int ANO_MINIMO = 2000;
    static final int ANO_MAXIMO = 2100;
    static final int TAMANHO_MAXIMO_DO_NOME = 120;

    /** Alteração sem usuário autenticado. */
    private static final String SEM_AUTOR = "sistema";

    private final FeriadoRepositorio feriados;
    private final EstabelecimentoRepositorio estabelecimentos;
    private final CalendarioServico calendario;
    private final PermissaoServico permissoes;
    private final Clock relogio;

    public FeriadoServico(
            FeriadoRepositorio feriados,
            EstabelecimentoRepositorio estabelecimentos,
            CalendarioServico calendario,
            PermissaoServico permissoes,
            Clock relogio) {
        this.feriados = feriados;
        this.estabelecimentos = estabelecimentos;
        this.calendario = calendario;
        this.permissoes = permissoes;
        this.relogio = relogio;
    }

    /** Nacionais, facultativos e cadastrados do estabelecimento no ano, em ordem de data. */
    @Transactional(readOnly = true)
    public List<FeriadoDTO> listar(Long estabelecimentoId, int ano) {
        exigirEstabelecimento(estabelecimentoId);
        exigirAno(ano);
        return calendario
                .datasNoPeriodo(
                        estabelecimentoId, LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31))
                .stream()
                .map(FeriadoDTO::de)
                .toList();
    }

    @Transactional
    public FeriadoDTO cadastrar(FeriadoCadastroDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException("Informe o feriado.");
        }
        exigirEstabelecimento(dto.estabelecimentoId());
        LocalDate data = exigirData(dto.data());
        String nome = exigirNome(dto.nome());
        Tipo tipo = exigirTipo(dto.tipo());
        exigirQueNaoSejaFeriadoNacional(data);
        Feriado novo =
                new Feriado(
                        dto.estabelecimentoId(),
                        data,
                        nome,
                        tipo,
                        Instant.now(relogio),
                        quemAltera());
        try {
            Feriado salvo = feriados.saveAndFlush(novo);
            return new FeriadoDTO(salvo.getId(), data, nome, tipo, false);
        } catch (DataIntegrityViolationException e) {
            // Corrida ou repetição: o índice único só aceita um feriado ativo por data.
            LOG.warn("Feriado recusado por já existir outro ativo na mesma data");
            throw new IllegalArgumentException("Já há um feriado cadastrado nesta data.");
        }
    }

    /** Tira do calendário; o registro fica no banco com quem e quando removeu. */
    @Transactional
    public void remover(Long id) {
        Feriado f =
                feriados.findById(id)
                        .filter(x -> !x.isRemovido())
                        .orElseThrow(() -> new IllegalArgumentException("Feriado não encontrado."));
        f.remover(Instant.now(relogio), quemAltera());
    }

    private void exigirEstabelecimento(Long id) {
        if (id == null || !estabelecimentos.existsById(id)) {
            throw new IllegalArgumentException("Estabelecimento não encontrado.");
        }
    }

    private static void exigirAno(int ano) {
        if (ano < ANO_MINIMO || ano > ANO_MAXIMO) {
            throw new IllegalArgumentException(
                    "Ano fora do intervalo aceito (" + ANO_MINIMO + " a " + ANO_MAXIMO + ").");
        }
    }

    private static LocalDate exigirData(LocalDate data) {
        if (data == null) {
            throw new IllegalArgumentException("Informe a data do feriado.");
        }
        exigirAno(data.getYear());
        return data;
    }

    private static String exigirNome(String nome) {
        String limpo = nome == null ? "" : nome.trim();
        if (limpo.isEmpty() || limpo.length() > TAMANHO_MAXIMO_DO_NOME) {
            throw new IllegalArgumentException(
                    "Informe o nome do feriado (até " + TAMANHO_MAXIMO_DO_NOME + " caracteres).");
        }
        return limpo;
    }

    private static Tipo exigirTipo(String tipo) {
        if (tipo == null || tipo.isBlank()) {
            return Tipo.FERIADO;
        }
        try {
            return Tipo.valueOf(tipo.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo inválido: use FERIADO ou FACULTATIVO.");
        }
    }

    private static void exigirQueNaoSejaFeriadoNacional(LocalDate data) {
        boolean nacional =
                CalendarioNacional.doAno(data.getYear()).stream()
                        .anyMatch(d -> d.data().equals(data) && d.tipo() == Tipo.FERIADO);
        if (nacional) {
            throw new IllegalArgumentException("Esta data já é feriado nacional.");
        }
    }

    private String quemAltera() {
        return permissoes.usuarioAtual().map(Usuario::getLogin).orElse(SEM_AUTOR);
    }
}
