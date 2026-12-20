package com.app.registro_ponto.servico;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * As regras de ligar e desligar o acesso de uma conta, iguais para quem tem e para quem não tem
 * funcionário vinculado.
 */
@Component
public class GuardaDeAcesso {

    private static final Logger LOG = LoggerFactory.getLogger(GuardaDeAcesso.class);

    private final UsuarioRepositorio usuarios;
    private final PermissaoServico permissoes;

    public GuardaDeAcesso(UsuarioRepositorio usuarios, PermissaoServico permissoes) {
        this.usuarios = usuarios;
        this.permissoes = permissoes;
    }

    /**
     * Antes de desativar ou rebaixar um administrador ativo, confere (com as linhas bloqueadas) que
     * sobra outro. Quem não é administrador ativo passa direto.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void exigirOutroAdministradorAtivo(Usuario alvo) {
        if (alvo == null || alvo.getPerfil() != Usuario.Perfil.ADMIN || !alvo.isAtivo()) {
            return;
        }
        boolean haOutro =
                usuarios.administradoresAtivosBloqueados().stream()
                        .anyMatch(admin -> !admin.getId().equals(alvo.getId()));
        if (!haOutro) {
            LOG.warn("Recusado: desativar ou rebaixar o último administrador ativo");
            throw new UltimoAdministradorException();
        }
    }

    /** Liga ou desliga a conta e registra quem fez no log de segurança. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void aplicarAtivo(Usuario alvo, boolean ativo) {
        if (alvo.isAtivo() == ativo) {
            return;
        }
        alvo.setAtivo(ativo);
        Long autor = permissoes.usuarioAtual().map(Usuario::getId).orElse(null);
        if (ativo) {
            EventosDeSeguranca.contaReativada(alvo.getId(), autor);
        } else {
            EventosDeSeguranca.contaDesativada(alvo.getId(), autor);
        }
        usuarios.save(alvo);
    }
}
