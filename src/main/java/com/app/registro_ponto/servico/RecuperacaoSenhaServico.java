package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.RecuperacaoSenhaPendenteDTO;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha.MotivoDeEncerramento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.repositorio.SolicitacaoRecuperacaoSenhaRepositorio;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pedidos "Esqueci minha senha". Sem e-mail, o RH atende pelo painel; a resposta a quem pede é
 * sempre a mesma, para não revelar se o login existe. Um pedido só some da fila quando acontece
 * algo que o resolve: o RH redefine a senha, a pessoa troca a senha, a pessoa lembra a senha e
 * entra, ou o RH dispensa.
 */
@Service
public class RecuperacaoSenhaServico {

    /** Teto da fila no painel: o RH atende os mais recentes e a fila nunca cresce sem limite. */
    private static final int LIMITE_DA_FILA = 100;

    /** Maior login que existe; acima disso a resposta é a mesma e nada é consultado. */
    private static final int TAMANHO_MAXIMO_DO_LOGIN = 100;

    /** Quem o RH pode atender: administrador e auditor são tratados só por um administrador. */
    private static final Set<Perfil> PERFIS_ATENDIDOS_PELO_RH =
            EnumSet.of(Perfil.FUNCIONARIO, Perfil.RH);

    private final UsuarioRepositorio usuarios;
    private final SolicitacaoRecuperacaoSenhaRepositorio solicitacoes;
    private final Clock relogio;

    public RecuperacaoSenhaServico(
            UsuarioRepositorio usuarios,
            SolicitacaoRecuperacaoSenhaRepositorio solicitacoes,
            Clock relogio) {
        this.usuarios = usuarios;
        this.solicitacoes = solicitacoes;
        this.relogio = relogio;
    }

    /** Registra o pedido quando há conta ativa; não devolve indício ao chamador. */
    @Transactional
    public void registrarSolicitacao(String loginInformado) {
        if (loginInformado == null
                || loginInformado.isBlank()
                || loginInformado.length() > TAMANHO_MAXIMO_DO_LOGIN) {
            return;
        }
        usuarios.findByLogin(loginInformado.trim())
                .filter(Usuario::isEnabled)
                .ifPresent(this::enfileirar);
    }

    private void enfileirar(Usuario usuario) {
        solicitacoes.abrirOuRessaltar(usuario.getId(), Instant.now(relogio));
        EventosDeSeguranca.esqueciSenhaSolicitado(usuario.getId());
    }

    /** A fila que quem consulta pode atender: o administrador vê todos; o RH, só os atendíveis. */
    @Transactional(readOnly = true)
    public List<RecuperacaoSenhaPendenteDTO> listarPendentes(Usuario quemConsulta) {
        return solicitacoes
                .pendentesDosPerfis(
                        perfisVisiveisPara(quemConsulta), PageRequest.of(0, LIMITE_DA_FILA))
                .stream()
                .map(RecuperacaoSenhaServico::paraDto)
                .toList();
    }

    /** O RH descarta um pedido sem mexer na senha (a pessoa avisou que lembrou, por exemplo). */
    @Transactional
    public boolean dispensar(Long id, Usuario quemDispensa) {
        return solicitacoes
                .findByIdAndEncerradoEmIsNull(id)
                .filter(s -> perfisVisiveisPara(quemDispensa).contains(s.getUsuario().getPerfil()))
                .map(s -> encerrar(s, MotivoDeEncerramento.DISPENSADO_PELO_RH, quemDispensa))
                .orElse(false);
    }

    /**
     * Encerra o pedido pendente do usuário, se houver. É chamado por quem muda a senha ou
     * autentica; sem pedido pendente não faz nada, então é barato no login.
     */
    @Transactional
    public void encerrarPendenteDe(Long usuarioId, MotivoDeEncerramento motivo, Usuario por) {
        if (usuarioId == null) {
            return;
        }
        solicitacoes
                .findByUsuarioIdAndEncerradoEmIsNull(usuarioId)
                .ifPresent(s -> encerrar(s, motivo, por));
    }

    /** Só o primeiro encerramento vale (e só ele vai para o log); devolve se foi este. */
    private boolean encerrar(
            SolicitacaoRecuperacaoSenha pedido, MotivoDeEncerramento motivo, Usuario por) {
        int encerrados =
                solicitacoes.encerrarSePendente(pedido.getId(), Instant.now(relogio), motivo, por);
        if (encerrados == 0) {
            return false;
        }
        EventosDeSeguranca.recuperacaoDeSenhaEncerrada(pedido.getUsuario().getId(), motivo.name());
        return true;
    }

    private static Set<Perfil> perfisVisiveisPara(Usuario quem) {
        return quem != null && quem.getPerfil() == Perfil.ADMIN
                ? EnumSet.allOf(Perfil.class)
                : PERFIS_ATENDIDOS_PELO_RH;
    }

    private static RecuperacaoSenhaPendenteDTO paraDto(SolicitacaoRecuperacaoSenha pedido) {
        Usuario usuario = pedido.getUsuario();
        boolean temFuncionario = usuario.getFuncionario() != null;
        return new RecuperacaoSenhaPendenteDTO(
                pedido.getId(),
                usuario.getId(),
                usuario.getLogin(),
                temFuncionario ? usuario.getFuncionario().getNome() : usuario.getLogin(),
                temFuncionario ? usuario.getFuncionario().getId() : null,
                usuario.getPerfil().name(),
                pedido.getSolicitadoEm());
    }
}
