package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.Cnpj;
import com.app.registro_ponto.dominio.Cpf;
import com.app.registro_ponto.dto.EstabelecimentoDTO;
import com.app.registro_ponto.dto.EstabelecimentoOpcaoDTO;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;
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
    private final Clock relogio;

    public EstabelecimentoServico(EstabelecimentoRepositorio estabelecimentos, Clock relogio) {
        this.estabelecimentos = estabelecimentos;
        this.relogio = relogio;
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
        e.setFuso(fusoValido(dto.getFuso()));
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
            exigirDocumentoIntactoSeHouverMarcacoes(e, documento);
            Optional<Estabelecimento> outro = estabelecimentos.findByDocumento(documento);
            if (outro.isPresent() && !outro.get().getId().equals(e.getId())) {
                throw new IllegalArgumentException("Já existe estabelecimento com esse documento.");
            }
            e.setDocumento(documento);
        }
        if (dto.getEndereco() != null) {
            e.setEndereco(enderecoValido(dto.getEndereco()));
        }
        if (dto.getFuso() != null) {
            e.setFuso(fusoValido(dto.getFuso()));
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

    /**
     * O documento do empregador entra no hash de cada marcação: trocá-lo depois da primeira
     * marcação faria a verificação da cadeia acusar adulteração em todas.
     */
    private static void exigirDocumentoIntactoSeHouverMarcacoes(
            Estabelecimento e, String novoDocumento) {
        if (e.getNsrAtual() > 0 && !e.getDocumento().equals(novoDocumento)) {
            throw new IllegalArgumentException(
                    "O documento não pode ser alterado: o estabelecimento já tem marcações.");
        }
    }

    /** Estabelecimentos ativos para escolher em um formulário (nome e id, sem documento). */
    @Transactional(readOnly = true)
    public List<EstabelecimentoOpcaoDTO> listarOpcoes() {
        return estabelecimentos
                .findByAtivoTrueOrderByNomeAsc(PageRequest.of(0, TAMANHO_MAXIMO_DA_PAGINA))
                .stream()
                .map(EstabelecimentoOpcaoDTO::de)
                .toList();
    }

    /**
     * Nesta versão o estabelecimento só aceita a zona de negócio da aplicação: gravar outra zona
     * deixaria a hora local da marcação e o "hoje" do banco de horas em zonas diferentes.
     */
    private String fusoValido(String informado) {
        String zonaDeNegocio = relogio.getZone().getId();
        if (informado == null || informado.isBlank()) {
            return zonaDeNegocio;
        }
        try {
            if (ZoneId.of(informado.trim()).equals(relogio.getZone())) {
                return zonaDeNegocio;
            }
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Fuso inválido.");
        }
        throw new IllegalArgumentException(
                "Nesta versão o fuso do estabelecimento precisa ser " + zonaDeNegocio + ".");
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
