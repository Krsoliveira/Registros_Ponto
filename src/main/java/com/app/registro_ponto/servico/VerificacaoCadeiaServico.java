package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.HashMarcacao;
import com.app.registro_ponto.dto.VerificacaoCadeiaDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.RegistroPonto;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Confere a cadeia de marcações de um estabelecimento: NSR sem lacuna, cada hash anterior igual ao
 * hash da marcação anterior, cada hash igual ao recalculado e o contador e o último hash do
 * estabelecimento iguais aos da última marcação (é o que denuncia a remoção da última marcação). Lê
 * por lotes, nunca a tabela inteira de uma vez.
 */
@Service
public class VerificacaoCadeiaServico {

    static final int TAMANHO_DO_LOTE = 500;

    private final EstabelecimentoRepositorio estabelecimentos;
    private final RegistroPontoRepositorio registros;
    private final EntityManager entityManager;

    public VerificacaoCadeiaServico(
            EstabelecimentoRepositorio estabelecimentos,
            RegistroPontoRepositorio registros,
            EntityManager entityManager) {
        this.estabelecimentos = estabelecimentos;
        this.registros = registros;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public VerificacaoCadeiaDTO verificar(Long estabelecimentoId) {
        Estabelecimento e =
                estabelecimentos
                        .findById(estabelecimentoId)
                        .orElseThrow(() ->
                                new IllegalArgumentException("Estabelecimento não encontrado."));

        long esperado = 1;
        long verificadas = 0;
        String hashAnterior = HashMarcacao.HASH_INICIAL;
        long cursor = 0;
        List<RegistroPonto> lote;
        do {
            lote =
                    registros.findByEstabelecimentoIdAndNsrGreaterThanOrderByNsrAsc(
                            e.getId(), cursor, PageRequest.ofSize(TAMANHO_DO_LOTE));
            for (RegistroPonto r : lote) {
                String problema = problemaDa(r, e, esperado, hashAnterior);
                if (problema != null) {
                    return VerificacaoCadeiaDTO.invalida(verificadas, esperado, problema);
                }
                hashAnterior = r.getHash();
                esperado++;
                verificadas++;
                cursor = r.getNsr();
            }
            entityManager.clear();
        } while (lote.size() == TAMANHO_DO_LOTE);

        // `e` saiu do contexto no clear(): rele para comparar com o estado atual do banco.
        Estabelecimento atual = estabelecimentos.findById(estabelecimentoId).orElseThrow();
        if (atual.getNsrAtual() != verificadas) {
            return VerificacaoCadeiaDTO.invalida(
                    verificadas,
                    verificadas + 1,
                    "O contador do estabelecimento é diferente do último NSR gravado.");
        }
        if (!atual.getUltimoHash().equals(hashAnterior)) {
            return VerificacaoCadeiaDTO.invalida(
                    verificadas,
                    Math.max(verificadas, 1),
                    "O último hash do estabelecimento é diferente do da última marcação.");
        }
        return VerificacaoCadeiaDTO.valida(verificadas);
    }

    /** Devolve o motivo da primeira divergência desta marcação, ou nulo se ela está íntegra. */
    private static String problemaDa(
            RegistroPonto r, Estabelecimento e, long nsrEsperado, String hashAnteriorEsperado) {
        if (r.getNsr() == null || r.getNsr() != nsrEsperado) {
            return "NSR com lacuna: esperava " + nsrEsperado + ".";
        }
        if (r.getInstanteMarcacao() == null
                || r.getInstanteGravacao() == null
                || r.getFusoMinutos() == null
                || r.getHash() == null
                || r.getHashAnterior() == null) {
            return "Campos obrigatórios da marcação ausentes.";
        }
        if (!hashAnteriorEsperado.equals(r.getHashAnterior())) {
            return "O hash anterior é diferente do hash da marcação anterior.";
        }
        String recalculado =
                HashMarcacao.calcular(
                        new HashMarcacao.Dados(
                                r.getNsr(),
                                r.getCpf(),
                                r.getInstanteMarcacao(),
                                r.getFusoMinutos(),
                                r.getInstanteGravacao(),
                                r.getTipoMarcacao().name(),
                                e.getDocumento(),
                                r.getHashAnterior()));
        if (!recalculado.equals(r.getHash())) {
            return "O hash gravado é diferente do recalculado: a marcação foi alterada.";
        }
        return null;
    }
}
