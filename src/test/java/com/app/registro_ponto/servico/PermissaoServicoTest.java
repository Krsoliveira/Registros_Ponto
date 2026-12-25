package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.AtualizarPermissaoDTO;
import com.app.registro_ponto.modelo.PermissaoPerfil;
import com.app.registro_ponto.modelo.RecursoPermissao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.PermissaoPerfilRepositorio;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class PermissaoServicoTest {

    private static final RecursoPermissao CRUD = RecursoPermissao.FUNCIONARIO_CRUD;

    /** O auditor fica fora da matriz: ela só guarda as permissões dos perfis configuráveis. */
    private static final int PERFIS_NA_MATRIZ = Perfil.values().length - 1;

    private PermissaoPerfilRepositorio repositorio;
    private PermissaoServico servico;

    @BeforeEach
    void preparar() {
        repositorio = mock(PermissaoPerfilRepositorio.class);
        servico = new PermissaoServico(repositorio);
    }

    @AfterEach
    void limparContexto() {
        SecurityContextHolder.clearContext();
    }

    private static void autenticarComo(Perfil perfil) {
        Usuario u = new Usuario();
        u.setLogin("usuario-" + perfil);
        u.setPerfil(perfil);
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
    }

    @Test
    @DisplayName("administrador sempre tem o recurso, sem consultar a tabela")
    void adminSempreTemRecurso() {
        autenticarComo(Perfil.ADMIN);

        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isTrue();
        verify(repositorio, never()).existsByRecursoAndPerfilAndPermitidoTrue(any(), any());
    }

    @Test
    @DisplayName("RH só tem o recurso se a tabela de permissões permitir")
    void rhDependeDaTabela() {
        autenticarComo(Perfil.RH);
        when(repositorio.existsByRecursoAndPerfilAndPermitidoTrue(CRUD, Perfil.RH))
                .thenReturn(true);
        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isTrue();

        when(repositorio.existsByRecursoAndPerfilAndPermitidoTrue(CRUD, Perfil.RH))
                .thenReturn(false);
        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isFalse();
    }

    @Test
    @DisplayName("o auditor nunca tem o recurso, nem se a tabela disser que sim")
    void auditorNuncaTemRecurso() {
        autenticarComo(Perfil.AUDITOR);
        when(repositorio.existsByRecursoAndPerfilAndPermitidoTrue(CRUD, Perfil.AUDITOR))
                .thenReturn(true);

        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isFalse();
        assertThat(servico.recursosDoUsuarioAtual()).isEmpty();
    }

    @Test
    @DisplayName("conceder cadastro ao auditor é recusado e nada é gravado")
    void naoConcedeAoAuditor() {
        AtualizarPermissaoDTO req = new AtualizarPermissaoDTO();
        req.setPerfis(List.of("ADMIN", "AUDITOR"));

        assertThatThrownBy(() -> servico.salvarPermissaoRecurso("FUNCIONARIO_CRUD", req))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("somente leitura");
        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("funcionário comum sem permissão não tem o recurso")
    void funcionarioSemPermissao() {
        autenticarComo(Perfil.FUNCIONARIO);

        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isFalse();
    }

    @Test
    @DisplayName("o funcionário nunca trata marcações, nem se a tabela disser que sim")
    void funcionarioNuncaTrataMarcacao() {
        autenticarComo(Perfil.FUNCIONARIO);
        RecursoPermissao tratar = RecursoPermissao.TRATAR_MARCACAO;
        when(repositorio.existsByRecursoAndPerfilAndPermitidoTrue(tratar, Perfil.FUNCIONARIO))
                .thenReturn(true);
        when(repositorio.findByPerfilAndPermitidoTrue(Perfil.FUNCIONARIO))
                .thenReturn(List.of(new PermissaoPerfil(tratar, Perfil.FUNCIONARIO, true)));

        assertThat(servico.temRecurso("TRATAR_MARCACAO")).isFalse();
        assertThat(servico.recursosDoUsuarioAtual()).isEmpty();
    }

    @Test
    @DisplayName("código de recurso desconhecido nega em vez de falhar")
    void recursoDesconhecidoNega() {
        autenticarComo(Perfil.ADMIN);

        assertThat(servico.temRecurso("INEXISTENTE")).isFalse();
        assertThat(servico.temRecurso(null)).isFalse();
    }

    @Test
    @DisplayName("sem autenticação ou com principal que não é Usuario, nega")
    void semAutenticacaoNega() {
        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isFalse();
        assertThat(servico.ehAdmin()).isFalse();

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken("texto", null, List.of()));
        assertThat(servico.temRecurso("FUNCIONARIO_CRUD")).isFalse();
    }

    @Test
    @DisplayName("ehAdmin vale só para o perfil ADMIN")
    void ehAdmin() {
        autenticarComo(Perfil.ADMIN);
        assertThat(servico.ehAdmin()).isTrue();

        autenticarComo(Perfil.RH);
        assertThat(servico.ehAdmin()).isFalse();

        autenticarComo(Perfil.FUNCIONARIO);
        assertThat(servico.ehAdmin()).isFalse();
    }

    @Test
    @DisplayName("ehAdmin reconhece a autoridade ROLE_ADMIN quando o principal não é Usuario")
    void ehAdminPorAutoridade() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "token", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThat(servico.ehAdmin()).isTrue();
    }

    @Test
    @DisplayName("administrador enxerga todos os recursos; sem login, nenhum")
    void recursosDoUsuario() {
        assertThat(servico.recursosDoUsuarioAtual()).isEmpty();

        autenticarComo(Perfil.ADMIN);
        assertThat(servico.recursosDoUsuarioAtual()).contains("FUNCIONARIO_CRUD");
    }

    private Map<Perfil, Boolean> salvarEObterPermitidos(String... perfis) {
        when(repositorio.findByRecursoAndPerfil(any(), any())).thenReturn(Optional.empty());
        AtualizarPermissaoDTO req = new AtualizarPermissaoDTO();
        req.setPerfis(List.of(perfis));

        servico.salvarPermissaoRecurso("FUNCIONARIO_CRUD", req);

        ArgumentCaptor<PermissaoPerfil> salvas = ArgumentCaptor.forClass(PermissaoPerfil.class);
        verify(repositorio, times(PERFIS_NA_MATRIZ)).save(salvas.capture());
        Map<Perfil, Boolean> resultado = new HashMap<>();
        salvas.getAllValues().forEach(p -> resultado.put(p.getPerfil(), p.isPermitido()));
        return resultado;
    }

    @Test
    @DisplayName("ADMIN nunca sai do recurso, mesmo omitido na lista")
    void adminNaoPodeSerRemovido() {
        Map<Perfil, Boolean> permitidos = salvarEObterPermitidos("RH");

        assertThat(permitidos)
                .containsEntry(Perfil.ADMIN, true)
                .containsEntry(Perfil.RH, true)
                .containsEntry(Perfil.FUNCIONARIO, false);
    }

    @Test
    @DisplayName("perfil omitido na lista perde o recurso")
    void perfilOmitidoPerde() {
        Map<Perfil, Boolean> permitidos = salvarEObterPermitidos("ADMIN");

        assertThat(permitidos)
                .containsEntry(Perfil.ADMIN, true)
                .containsEntry(Perfil.RH, false)
                .containsEntry(Perfil.FUNCIONARIO, false);
    }

    @Test
    @DisplayName("aceita o código do perfil em minúsculas e com espaços")
    void codigoNormalizado() {
        Map<Perfil, Boolean> permitidos = salvarEObterPermitidos("  rh ");

        assertThat(permitidos).containsEntry(Perfil.RH, true);
    }

    @Test
    @DisplayName("lista vazia, nula ou com perfil inválido é recusada sem gravar")
    void entradasInvalidasNaoGravam() {
        AtualizarPermissaoDTO vazia = new AtualizarPermissaoDTO();
        vazia.setPerfis(List.of());
        AtualizarPermissaoDTO nula = new AtualizarPermissaoDTO();
        AtualizarPermissaoDTO invalida = new AtualizarPermissaoDTO();
        invalida.setPerfis(List.of("SUPERUSUARIO"));

        assertThatThrownBy(() -> servico.salvarPermissaoRecurso("FUNCIONARIO_CRUD", vazia))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servico.salvarPermissaoRecurso("FUNCIONARIO_CRUD", nula))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servico.salvarPermissaoRecurso("FUNCIONARIO_CRUD", invalida))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Perfil inválido");
        verify(repositorio, never()).save(any());
    }

    @Test
    @DisplayName("recurso inexistente é recusado ao consultar e ao salvar")
    void recursoInvalido() {
        AtualizarPermissaoDTO req = new AtualizarPermissaoDTO();
        req.setPerfis(List.of("ADMIN"));

        assertThatThrownBy(() -> servico.getPermissaoRecurso("NAO_EXISTE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Recurso inválido");
        assertThatThrownBy(() -> servico.salvarPermissaoRecurso("NAO_EXISTE", req))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("permissões padrão: ADMIN e RH no CRUD, funcionário comum não")
    void permissoesPadrao() {
        when(repositorio.findByRecursoAndPerfil(any(), any())).thenReturn(Optional.empty());

        servico.garantirPermissoesPadrao();

        ArgumentCaptor<PermissaoPerfil> salvas = ArgumentCaptor.forClass(PermissaoPerfil.class);
        verify(repositorio, times(RecursoPermissao.values().length * PERFIS_NA_MATRIZ))
                .save(salvas.capture());
        Map<Perfil, Boolean> doCrud = new HashMap<>();
        salvas.getAllValues().stream()
                .filter(p -> p.getRecurso() == CRUD)
                .forEach(p -> doCrud.put(p.getPerfil(), p.isPermitido()));
        assertThat(doCrud)
                .containsEntry(Perfil.ADMIN, true)
                .containsEntry(Perfil.RH, true)
                .containsEntry(Perfil.FUNCIONARIO, false);
    }

    @Test
    @DisplayName("permissões já configuradas não são sobrescritas pelo padrão")
    void padraoNaoSobrescreve() {
        when(repositorio.findByRecursoAndPerfil(any(), any()))
                .thenReturn(Optional.of(new PermissaoPerfil(CRUD, Perfil.RH, false)));

        servico.garantirPermissoesPadrao();

        verify(repositorio, never()).save(any());
    }
}
