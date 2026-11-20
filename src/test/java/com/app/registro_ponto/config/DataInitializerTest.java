package com.app.registro_ponto.config;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import com.app.registro_ponto.servico.PermissaoServico;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataInitializerTest {

    private UsuarioRepositorio repositorio;
    private PasswordEncoder encoder;
    private PermissaoServico permissoes;

    @BeforeEach
    void preparar() {
        repositorio = mock(UsuarioRepositorio.class);
        encoder = mock(PasswordEncoder.class);
        permissoes = mock(PermissaoServico.class);
        when(encoder.encode(anyString())).thenAnswer(i -> "hash(" + i.getArgument(0) + ")");
    }

    private DataInitializer inicializador(String senhaInicial, boolean permitirEfemera) {
        return new DataInitializer(repositorio, encoder, permissoes, senhaInicial, permitirEfemera);
    }

    @Test
    void criaAdminComASenhaConfigurada() {
        when(repositorio.existsByLogin("admin")).thenReturn(false);

        inicializador("senha-forte-do-ambiente", false).run();

        ArgumentCaptor<Usuario> salvo = ArgumentCaptor.forClass(Usuario.class);
        verify(repositorio).save(salvo.capture());
        assertEquals("admin", salvo.getValue().getLogin());
        assertEquals(Usuario.Perfil.ADMIN, salvo.getValue().getPerfil());
        assertEquals("hash(senha-forte-do-ambiente)", salvo.getValue().getSenha());
        verify(permissoes).garantirPermissoesPadrao();
    }

    @Test
    void semSenhaEForaDeDevAFalhaEmVezDeUsarSenhaFixa() {
        when(repositorio.existsByLogin("admin")).thenReturn(false);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> inicializador("", false).run());

        assertTrue(e.getMessage().contains("ADMIN_SENHA_INICIAL"));
        verify(repositorio, never()).save(any());
    }

    @Test
    void emDevGeraSenhaAleatoriaQueNaoEAAntigaPadrao() {
        when(repositorio.existsByLogin("admin")).thenReturn(false);

        inicializador("", true).run();

        ArgumentCaptor<String> senhaCodificada = ArgumentCaptor.forClass(String.class);
        verify(encoder).encode(senhaCodificada.capture());
        assertFalse(senhaCodificada.getValue().isBlank());
        assertFalse(senhaCodificada.getValue().equals("admin123"));
        verify(repositorio).save(any(Usuario.class));
    }

    @Test
    void adminExistenteNaoEhRecriadoNemExigeSenha() {
        when(repositorio.existsByLogin("admin")).thenReturn(true);

        inicializador("", false).run();

        verify(repositorio, never()).save(any());
        verify(permissoes).garantirPermissoesPadrao();
    }
}
