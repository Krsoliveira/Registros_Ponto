package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.PoliticaDeSenha;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha.MotivoDeEncerramento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A conta do próprio usuário: troca de senha. */
@Service
public class ContaServico {

    private final UsuarioRepositorio usuarios;
    private final PasswordEncoder codificador;
    private final Clock relogio;
    private final RecuperacaoSenhaServico recuperacao;

    public ContaServico(
            UsuarioRepositorio usuarios,
            PasswordEncoder codificador,
            Clock relogio,
            RecuperacaoSenhaServico recuperacao) {
        this.recuperacao = recuperacao;
        this.usuarios = usuarios;
        this.codificador = codificador;
        this.relogio = relogio;
    }

    /**
     * Troca a senha de quem está logado. Confere a senha atual primeiro (sem isso, um token roubado
     * bastaria para tomar a conta), depois a política, e a nova precisa ser diferente da atual. A
     * troca derruba os tokens anteriores e encerra a condição de senha provisória.
     */
    @Transactional
    public Usuario trocarSenha(String login, String senhaAtual, String novaSenha) {
        Usuario usuario =
                usuarios.findByLogin(login).orElseThrow(SenhaAtualIncorretaException::new);
        if (!PoliticaDeSenha.cabeNoBcrypt(senhaAtual)
                || !codificador.matches(senhaAtual, usuario.getPassword())) {
            throw new SenhaAtualIncorretaException();
        }
        Funcionario funcionario = usuario.getFuncionario();
        PoliticaDeSenha.validar(
                novaSenha,
                usuario.getLogin(),
                funcionario == null ? null : funcionario.getMatricula());
        if (codificador.matches(novaSenha, usuario.getPassword())) {
            throw new IllegalArgumentException("A nova senha precisa ser diferente da atual.");
        }
        usuario.definirSenha(codificador.encode(novaSenha), false, Instant.now(relogio));
        Usuario salvo = usuarios.save(usuario);
        recuperacao.encerrarPendenteDe(
                salvo.getId(), MotivoDeEncerramento.SENHA_TROCADA_PELO_USUARIO, null);
        return salvo;
    }
}
