package com.app.registro_ponto.controlador;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.LoginRequestDTO;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.seguranca.ControleDeTentativas;
import com.app.registro_ponto.seguranca.JwtUtil;
import com.app.registro_ponto.servico.ContaServico;
import com.app.registro_ponto.servico.RecuperacaoSenhaServico;
import com.app.registro_ponto.servico.SessaoServico;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/** O encerramento do pedido de senha é efeito secundário do login: nunca pode impedir a entrada. */
class AuthControladorPedidoDeSenhaTest {

    @Test
    @DisplayName("se encerrar o pedido pendente falhar, o login ainda devolve 200")
    void falhaAoEncerrarOPedidoNaoDerrubaOLogin() {
        Usuario usuario = new Usuario();
        usuario.setId(7L);
        usuario.setLogin("pessoa");
        usuario.setPerfil(Usuario.Perfil.FUNCIONARIO);
        AuthenticationManager gerente = mock(AuthenticationManager.class);
        when(gerente.authenticate(any()))
                .thenReturn(UsernamePasswordAuthenticationToken.authenticated(usuario, null, null));
        ControleDeTentativas tentativas = mock(ControleDeTentativas.class);
        when(tentativas.bloqueadoPor(any(), any())).thenReturn(Duration.ZERO);
        SessaoServico sessoes = mock(SessaoServico.class);
        when(sessoes.iniciar(usuario)).thenReturn(usuario);
        RecuperacaoSenhaServico recuperacao = mock(RecuperacaoSenhaServico.class);
        doThrow(new IllegalStateException("banco fora do ar"))
                .when(recuperacao)
                .encerrarPendenteDe(anyLong(), any(), any());
        AuthControlador controlador =
                new AuthControlador(
                        gerente,
                        mock(JwtUtil.class),
                        tentativas,
                        mock(ContaServico.class),
                        sessoes,
                        recuperacao);
        LoginRequestDTO pedido = new LoginRequestDTO();
        pedido.setLogin("pessoa");
        pedido.setSenha("qualquer");

        ResponseEntity<?> resposta = controlador.login(pedido, new MockHttpServletRequest());

        assertThat(resposta.getStatusCode().value()).isEqualTo(200);
    }
}
