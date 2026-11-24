package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.JanelaDeTratamento;
import com.app.registro_ponto.dominio.Marcacao;
import com.app.registro_ponto.dto.PendenciaDeMarcacaoDTO;
import com.app.registro_ponto.dto.PendenciasDaPessoaDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quem da equipe tem marcação incompleta (#127). Uma consulta só de marcações efetivas dos últimos
 * dias e uma de funcionários, agrupadas em memória: sem consulta por pessoa. A regra de pendência é
 * a mesma da tela do próprio funcionário.
 */
@Service
public class PendenciasDaEquipeServico {

    private final MarcacoesEfetivas marcacoesEfetivas;
    private final FuncionarioRepositorio funcionarios;
    private final RegistroPontoServico registroPontoServico;
    private final Clock relogio;

    public PendenciasDaEquipeServico(
            MarcacoesEfetivas marcacoesEfetivas,
            FuncionarioRepositorio funcionarios,
            RegistroPontoServico registroPontoServico,
            Clock relogio) {
        this.marcacoesEfetivas = marcacoesEfetivas;
        this.funcionarios = funcionarios;
        this.registroPontoServico = registroPontoServico;
        this.relogio = relogio;
    }

    /** Só quem tem pendência, em ordem de nome; funcionário desativado não entra. */
    @Transactional(readOnly = true)
    public Page<PendenciasDaPessoaDTO> listar(PageRequest pedido) {
        LocalDate hoje = LocalDate.now(relogio);
        LocalDateTime inicio = hoje.minusDays(JanelaDeTratamento.DIAS).atStartOfDay();
        Map<Long, List<Marcacao>> porFuncionario =
                marcacoesEfetivas.detodos(inicio, hoje.atStartOfDay()).stream()
                        .collect(Collectors.groupingBy(Marcacao::idDoFuncionario));
        Map<Long, Funcionario> ativos =
                funcionarios.findAllById(porFuncionario.keySet()).stream()
                        .filter(Funcionario::isAtivo)
                        .collect(Collectors.toMap(Funcionario::getId, f -> f));

        List<PendenciasDaPessoaDTO> comPendencia =
                ativos.values().stream()
                        .sorted(Comparator.comparing(Funcionario::getNome))
                        .map(f -> daPessoa(f, porFuncionario.get(f.getId()), hoje))
                        .filter(p -> !p.pendencias().isEmpty())
                        .toList();

        int de = (int) Math.min(pedido.getOffset(), comPendencia.size());
        int ate = Math.min(de + pedido.getPageSize(), comPendencia.size());
        return new PageImpl<>(comPendencia.subList(de, ate), pedido, comPendencia.size());
    }

    private PendenciasDaPessoaDTO daPessoa(
            Funcionario f, List<Marcacao> marcacoes, LocalDate hoje) {
        List<PendenciaDeMarcacaoDTO> pendencias =
                registroPontoServico.pendenciasDe(marcacoes, hoje);
        return new PendenciasDaPessoaDTO(f.getMatricula(), f.getNome(), pendencias);
    }
}
