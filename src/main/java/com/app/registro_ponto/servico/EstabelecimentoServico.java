package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.Cnpj;
import com.app.registro_ponto.dominio.Cpf;
import com.app.registro_ponto.dto.EstabelecimentoDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EstabelecimentoServico {

    public static final int TAMANHO_MAXIMO_DA_PAGINA = 100;
    public static final int TAMANHO_PADRAO_DA_PAGINA = 20;
    private static final int TAMANHO_MAXIMO_DO_NOME = 160;
    private static final int TAMANHO_MAXIMO_DO_ENDERECO = 255;

    private final EstabelecimentoRepositorio estabelecimentos;

    public EstabelecimentoServico(EstabelecimentoRepositorio estabelecimentos) {
        this.estabelecimentos = estabelecimentos;
    }

    @Transactional
    public EstabelecimentoDTO criar(EstabelecimentoDTO dto) {
        String nome = nomeValido(dto.getNome());
        String documento = documentoValido(dto.getDocumento());
        if (estabelecimentos.findByDocumento(documento).isPresent()) {
            throw new IllegalArgumentException("Já existe estabelecimento com esse documento.");
        }
        Estabelecimento e = new Estabelecimento();
        e.setNome(nome);
        e.setDocumento(documento);
        e.setEndereco(enderecoValido(dto.getEndereco()));
        return EstabelecimentoDTO.de(estabelecimentos.save(e));
    }

    @Transactional
    public EstabelecimentoDTO atualizar(Long id, EstabelecimentoDTO dto) {
        Estabelecimento e =
                estabelecimentos
                        .findById(id)
                        .orElseThrow(() ->
                                new IllegalArgumentException("Estabelecimento não encontrado."));
        if (dto.getNome() != null) {
            e.setNome(nomeValido(dto.getNome()));
        }
        if (dto.getDocumento() != null) {
            String documento = documentoValido(dto.getDocumento());
            Optional<Estabelecimento> outro = estabelecimentos.findByDocumento(documento);
            if (outro.isPresent() && !outro.get().getId().equals(e.getId())) {
                throw new IllegalArgumentException("Já existe estabelecimento com esse documento.");
            }
            e.setDocumento(documento);
        }
        if (dto.getEndereco() != null) {
            e.setEndereco(enderecoValido(dto.getEndereco()));
        }
        if (dto.getAtivo() != null) {
            e.setAtivo(dto.getAtivo());
        }
        return EstabelecimentoDTO.de(estabelecimentos.save(e));
    }

    @Transactional(readOnly = true)
    public List<EstabelecimentoDTO> listar(int pagina, int tamanho) {
        int tamanhoLimitado = Math.min(Math.max(tamanho, 1), TAMANHO_MAXIMO_DA_PAGINA);
        return estabelecimentos
                .findAll(PageRequest.of(Math.max(pagina, 0), tamanhoLimitado))
                .stream()
                .map(EstabelecimentoDTO::de)
                .toList();
    }

    private static String nomeValido(String nome) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("Nome do estabelecimento é obrigatório.");
        }
        String limpo = nome.trim();
        if (limpo.length() > TAMANHO_MAXIMO_DO_NOME) {
            throw new IllegalArgumentException("Nome do estabelecimento longo demais.");
        }
        return limpo;
    }

    private static String enderecoValido(String endereco) {
        if (endereco == null || endereco.isBlank()) {
            return null;
        }
        String limpo = endereco.trim();
        if (limpo.length() > TAMANHO_MAXIMO_DO_ENDERECO) {
            throw new IllegalArgumentException("Endereço longo demais.");
        }
        return limpo;
    }

    /** O empregador pode ser pessoa jurídica (CNPJ) ou física (CPF). */
    private static String documentoValido(String documento) {
        if (documento == null || documento.isBlank()) {
            throw new IllegalArgumentException("Documento do empregador é obrigatório.");
        }
        return Cnpj.tentar(documento)
                .map(Cnpj::valor)
                .or(() -> Cpf.tentar(documento).map(Cpf::digitos))
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Documento do empregador inválido: informe um CNPJ ou CPF válido."));
    }
}
