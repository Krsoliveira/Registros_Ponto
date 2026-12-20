package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.PoliticaDeSenha;
import com.app.registro_ponto.dto.ContaDeAcessoDTO;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha.MotivoDeEncerramento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import java.time.Clock;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * As contas de acesso sem funcionário vinculado (#230), como o administrador criado na instalação.
 * Quem tem funcionário é gerido pelo cadastro dele.
 */
@Service
public class ContaDeAcessoServico {

    private final UsuarioRepositorio usuarios;
    private final GuardaDeAcesso guarda;
    private final GeradorDeSenhaProvisoria geradorDeSenha;
    private final PasswordEncoder codificador;
    private final RecuperacaoSenhaServico recuperacao;
    private final Clock relogio;

    public ContaDeAcessoServico(
            UsuarioRepositorio usuarios,
            GuardaDeAcesso guarda,
            GeradorDeSenhaProvisoria geradorDeSenha,
            PasswordEncoder codificador,
            RecuperacaoSenhaServico recuperacao,
            Clock relogio) {
        this.usuarios = usuarios;
        this.guarda = guarda;
        this.geradorDeSenha = geradorDeSenha;
        this.codificador = codificador;
        this.recuperacao = recuperacao;
        this.relogio = relogio;
    }

    @Transactional(readOnly = true)
    public Page<ContaDeAcessoDTO> listar(Usuario quem, int pagina, int tamanho) {
        return usuarios.findByFuncionarioIsNull(
                        PaginacaoDaApi.pedido(pagina, tamanho, Sort.by("login").ascending()))
                .map(u -> ContaDeAcessoDTO.de(u, quem));
    }

    @Transactional
    public ContaDeAcessoDTO desativar(Long id, Usuario quem) {
        Usuario alvo = contaDeOutraPessoa(id, quem, "Você não pode desativar a própria conta.");
        guarda.exigirOutroAdministradorAtivo(alvo);
        // Conta de administração: reativar não pode trazer o token antigo de volta.
        alvo.setSessaoAtual(null);
        guarda.aplicarAtivo(alvo, false);
        return ContaDeAcessoDTO.de(alvo, quem);
    }

    @Transactional
    public ContaDeAcessoDTO ativar(Long id, Usuario quem) {
        Usuario alvo = conta(id);
        guarda.aplicarAtivo(alvo, true);
        return ContaDeAcessoDTO.de(alvo, quem);
    }

    /** Senha aleatória, devolvida uma única vez. O texto não vai para o log. */
    @Transactional
    public String gerarSenhaProvisoria(Long id, Usuario quem) {
        Usuario alvo = contaDeOutraPessoa(id, quem, "Para a própria senha, use a troca de senha.");
        String senha = geradorDeSenha.gerar();
        PoliticaDeSenha.validar(senha, alvo.getLogin(), alvo.getLogin());
        // Definida por outra pessoa: provisória, e derruba os tokens que a conta já tinha.
        alvo.definirSenha(codificador.encode(senha), true, Instant.now(relogio));
        // O instante do token só tem segundos: encerrar a sessão não depende do relógio.
        alvo.setSessaoAtual(null);
        usuarios.save(alvo);
        EventosDeSeguranca.senhaDefinidaPeloRh(alvo.getId(), quem.getId());
        recuperacao.encerrarPendenteDe(
                alvo.getId(), MotivoDeEncerramento.SENHA_REDEFINIDA_PELO_RH, quem);
        return senha;
    }

    private Usuario contaDeOutraPessoa(Long id, Usuario quem, String recusa) {
        Usuario alvo = conta(id);
        if (alvo.getId().equals(quem.getId())) {
            throw new IllegalArgumentException(recusa);
        }
        return alvo;
    }

    private Usuario conta(Long id) {
        return usuarios.findById(id)
                .filter(u -> u.getFuncionario() == null)
                .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
    }
}
