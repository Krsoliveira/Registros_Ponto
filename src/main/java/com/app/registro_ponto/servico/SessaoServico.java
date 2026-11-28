package com.app.registro_ponto.servico;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uma sessão por usuário: cada login (e cada troca de senha) abre uma sessão nova e a anterior
 * deixa de valer na próxima requisição dela. Sair encerra a sessão no servidor, não só no
 * navegador.
 */
@Service
public class SessaoServico {

    private final UsuarioRepositorio usuarios;

    public SessaoServico(UsuarioRepositorio usuarios) {
        this.usuarios = usuarios;
    }

    /** Abre uma sessão nova e devolve o usuário atualizado (com o id da sessão para o token). */
    @Transactional
    public Usuario iniciar(Usuario usuario) {
        Usuario atual = usuarios.findById(usuario.getId()).orElseThrow();
        if (atual.getSessaoAtual() != null) {
            EventosDeSeguranca.sessaoSubstituida(atual.getId());
        }
        atual.setSessaoAtual(UUID.randomUUID());
        return usuarios.save(atual);
    }

    /** O botão Sair: o token que estava no navegador deixa de valer na hora. */
    @Transactional
    public void encerrar(Usuario usuario) {
        usuarios.findById(usuario.getId())
                .ifPresent(atual -> {
                    atual.setSessaoAtual(null);
                    usuarios.save(atual);
                });
    }
}
