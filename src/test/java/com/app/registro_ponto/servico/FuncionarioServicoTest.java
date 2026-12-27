package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.app.registro_ponto.dto.FuncionarioAtualizacaoDTO;
import com.app.registro_ponto.dto.FuncionarioDTO;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.CargoRepositorio;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FeriadoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;

class FuncionarioServicoTest {

    private static final long ID_ALVO = 10L;
    private static final long ID_DO_CHAMADOR = 20L;

    /** CPF de exemplo com dígitos verificadores corretos (não é de pessoa real). */
    private static final String CPF_VALIDO = "52998224725";

    private static final String OUTRO_CPF_VALIDO = "11144477735";

    private FuncionarioRepositorio funcionarios;
    private UsuarioRepositorio usuarios;
    private PasswordEncoder codificador;
    private PermissaoServico permissoes;
    private EstabelecimentoRepositorio estabelecimentos;
    private RecuperacaoSenhaServico recuperacao;
    private FuncionarioServico servico;
    private Funcionario alvo;

    @BeforeEach
    void preparar() {
        funcionarios = mock(FuncionarioRepositorio.class);
        usuarios = mock(UsuarioRepositorio.class);
        codificador = mock(PasswordEncoder.class);
        permissoes = mock(PermissaoServico.class);
        estabelecimentos = mock(EstabelecimentoRepositorio.class);
        recuperacao = mock(RecuperacaoSenhaServico.class);
        servico =
                new FuncionarioServico(
                        funcionarios,
                        mock(CargoRepositorio.class),
                        usuarios,
                        codificador,
                        permissoes,
                        estabelecimentos,
                        new GeradorDeSenhaProvisoria(),
                        new JornadaServico(
                                mock(JornadaFuncionarioRepositorio.class),
                                new CalendarioServico(mock(FeriadoRepositorio.class)),
                                Clock.systemUTC(),
                                org.mockito.Mockito.mock(FeriasServico.class)),
                        recuperacao,
                        new GuardaDeAcesso(usuarios, permissoes),
                        Clock.systemUTC());
        alvo = funcionario(ID_ALVO, "Alvo");
        when(funcionarios.findById(ID_ALVO)).thenReturn(Optional.of(alvo));
        when(funcionarios.save(any(Funcionario.class))).thenAnswer(i -> i.getArgument(0));
        when(funcionarios.saveAndFlush(any(Funcionario.class))).thenAnswer(i -> i.getArgument(0));
        when(usuarios.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        when(codificador.encode(anyString())).thenAnswer(i -> "hash(" + i.getArgument(0) + ")");
    }

    private static Funcionario funcionario(long id, String nome) {
        Funcionario f = new Funcionario("M" + id, nome, "Comercial", 40);
        f.setId(id);
        return f;
    }

    private Usuario usuarioDoAlvo(Perfil perfil) {
        Usuario u = new Usuario();
        u.setLogin(alvo.getMatricula());
        u.setPerfil(perfil);
        u.setFuncionario(alvo);
        when(usuarios.findByFuncionarioId(ID_ALVO)).thenReturn(Optional.of(u));
        return u;
    }

    private void chamadorEhAdmin() {
        when(permissoes.ehAdmin()).thenReturn(true);
    }

    private void chamadorEhRh(long idDoFuncionarioDoChamador) {
        when(permissoes.ehAdmin()).thenReturn(false);
        Usuario rh = new Usuario();
        rh.setPerfil(Perfil.RH);
        rh.setFuncionario(funcionario(idDoFuncionarioDoChamador, "RH"));
        when(permissoes.usuarioAtual()).thenReturn(Optional.of(rh));
    }

    private static FuncionarioDTO cadastro(String perfil) {
        FuncionarioDTO dto = new FuncionarioDTO();
        dto.setMatricula("N001");
        dto.setNome("Novo");
        dto.setCpf(CPF_VALIDO);
        dto.setPerfil(perfil);
        return dto;
    }

    private static FuncionarioAtualizacaoDTO atualizacao(String nome, String perfil) {
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setNome(nome);
        dto.setPerfil(perfil);
        return dto;
    }

    @Test
    @DisplayName("quem não é administrador não cadastra administrador e nada é gravado")
    void naoAdminNaoCadastraAdmin() {
        chamadorEhRh(ID_DO_CHAMADOR);

        assertThatThrownBy(() -> servico.cadastrar(cadastro("ADMIN")))
                .isInstanceOf(AccessDeniedException.class);

        verify(funcionarios, never()).save(any());
        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("administrador cadastra administrador")
    void adminCadastraAdmin() {
        chamadorEhAdmin();

        servico.cadastrar(cadastro("ADMIN"));

        ArgumentCaptor<Usuario> salvo = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarios).save(salvo.capture());
        assertThat(salvo.getValue().getPerfil()).isEqualTo(Perfil.ADMIN);
    }

    @Test
    @DisplayName("sem perfil informado o cadastro feito por RH vira funcionário comum")
    void semPerfilViraFuncionario() {
        chamadorEhRh(ID_DO_CHAMADOR);

        servico.cadastrar(cadastro(null));

        ArgumentCaptor<Usuario> salvo = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarios).save(salvo.capture());
        assertThat(salvo.getValue().getPerfil()).isEqualTo(Perfil.FUNCIONARIO);
    }

    @Test
    @DisplayName("RH não altera usuário administrador e o nome não muda antes da recusa")
    void rhNaoAlteraAdmin() {
        usuarioDoAlvo(Perfil.ADMIN);
        chamadorEhRh(ID_DO_CHAMADOR);

        assertThatThrownBy(() -> servico.atualizar(ID_ALVO, atualizacao("Outro nome", null)))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(alvo.getNome()).isEqualTo("Alvo");
        verify(funcionarios, never()).save(any());
    }

    @Test
    @DisplayName("RH não promove ninguém a administrador")
    void rhNaoPromove() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        chamadorEhRh(ID_DO_CHAMADOR);

        assertThatThrownBy(() -> servico.atualizar(ID_ALVO, atualizacao(null, "ADMIN")))
                .isInstanceOf(AccessDeniedException.class);

        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("RH não altera o próprio perfil, mesmo para um perfil menor")
    void rhNaoAlteraOProprioPerfil() {
        usuarioDoAlvo(Perfil.RH);
        chamadorEhRh(ID_ALVO);

        assertThatThrownBy(() -> servico.atualizar(ID_ALVO, atualizacao(null, "FUNCIONARIO")))
                .isInstanceOf(AccessDeniedException.class);

        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("RH atualiza os dados de um funcionário comum")
    void rhAtualizaFuncionarioComum() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        chamadorEhRh(ID_DO_CHAMADOR);

        servico.atualizar(ID_ALVO, atualizacao("Nome corrigido", null));

        assertThat(alvo.getNome()).isEqualTo("Nome corrigido");
        verify(funcionarios).saveAndFlush(alvo);
    }

    @Test
    @DisplayName("administrador atualiza outro administrador")
    void adminAtualizaAdmin() {
        usuarioDoAlvo(Perfil.ADMIN);
        chamadorEhAdmin();

        servico.atualizar(ID_ALVO, atualizacao("Nome corrigido", null));

        assertThat(alvo.getNome()).isEqualTo("Nome corrigido");
    }

    @Test
    @DisplayName("RH não desativa nem reativa administrador")
    void rhNaoDesativaAdmin() {
        Usuario admin = usuarioDoAlvo(Perfil.ADMIN);
        chamadorEhRh(ID_DO_CHAMADOR);

        assertThatThrownBy(() -> servico.desativar(ID_ALVO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> servico.ativar(ID_ALVO)).isInstanceOf(AccessDeniedException.class);

        assertThat(admin.isAtivo()).isTrue();
        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("RH não redefine a senha de administrador e a senha nova nem é codificada")
    void rhNaoRedefineSenhaDeAdmin() {
        usuarioDoAlvo(Perfil.ADMIN);
        chamadorEhRh(ID_DO_CHAMADOR);

        assertThatThrownBy(() -> servico.redefinirSenha(ID_ALVO, "Tomada-de-conta-1"))
                .isInstanceOf(AccessDeniedException.class);

        verify(codificador, never()).encode(anyString());
        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("RH redefine a senha de funcionário comum")
    void rhRedefineSenhaDeComum() {
        Usuario comum = usuarioDoAlvo(Perfil.FUNCIONARIO);
        chamadorEhRh(ID_DO_CHAMADOR);

        servico.redefinirSenha(ID_ALVO, "Senha-nova-1");

        assertThat(comum.getSenha()).isEqualTo("hash(Senha-nova-1)");
    }

    @Test
    @DisplayName("cadastro sem CPF é recusado e nada é gravado")
    void cadastroSemCpf() {
        chamadorEhAdmin();
        FuncionarioDTO dto = cadastro(null);
        dto.setCpf(null);

        assertThatThrownBy(() -> servico.cadastrar(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF é obrigatório.");

        verify(funcionarios, never()).saveAndFlush(any());
        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("cadastro com CPF inválido é recusado sem repetir o CPF na mensagem")
    void cadastroComCpfInvalido() {
        chamadorEhAdmin();
        FuncionarioDTO dto = cadastro(null);
        dto.setCpf("12345678900");

        assertThatThrownBy(() -> servico.cadastrar(dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF inválido.")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("12345678900"));

        verify(funcionarios, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("cadastro com CPF já usado por outro funcionário é recusado")
    void cadastroComCpfRepetido() {
        chamadorEhAdmin();
        when(funcionarios.existsByCpf(CPF_VALIDO)).thenReturn(true);

        assertThatThrownBy(() -> servico.cadastrar(cadastro(null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF já cadastrado.");

        verify(funcionarios, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("cadastro guarda só os dígitos do CPF, mesmo vindo com máscara")
    void cadastroGuardaSoDigitos() {
        chamadorEhAdmin();
        FuncionarioDTO dto = cadastro(null);
        dto.setCpf("529.982.247-25");

        servico.cadastrar(dto);

        ArgumentCaptor<Funcionario> salvo = ArgumentCaptor.forClass(Funcionario.class);
        verify(funcionarios).saveAndFlush(salvo.capture());
        assertThat(salvo.getValue().getCpf()).isEqualTo(CPF_VALIDO);
    }

    @Test
    @DisplayName("a resposta do cadastro traz o CPF mascarado, nunca completo")
    void respostaMascarada() {
        chamadorEhAdmin();

        var resposta = servico.cadastrar(cadastro(null));

        assertThat(resposta.getCpfMascarado()).isEqualTo("529.***.***-25");
    }

    @Test
    @DisplayName("corrida: violação de unicidade no banco vira erro de negócio, não 500")
    void corridaViraErroDeNegocio() {
        chamadorEhAdmin();
        when(funcionarios.saveAndFlush(any(Funcionario.class)))
                .thenThrow(new DataIntegrityViolationException("uk_funcionarios_cpf"));

        assertThatThrownBy(() -> servico.cadastrar(cadastro(null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Matrícula ou CPF já cadastrado.");
        verify(usuarios, never()).save(any());
    }

    @Test
    @DisplayName("RH preenche o CPF de quem ainda não tem")
    void rhPreencheCpfVazio() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        chamadorEhRh(ID_DO_CHAMADOR);
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setCpf(CPF_VALIDO);

        servico.atualizar(ID_ALVO, dto);

        assertThat(alvo.getCpf()).isEqualTo(CPF_VALIDO);
    }

    @Test
    @DisplayName("RH não troca um CPF que já está cadastrado")
    void rhNaoTrocaCpfExistente() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        alvo.setCpf(CPF_VALIDO);
        chamadorEhRh(ID_DO_CHAMADOR);
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setCpf(OUTRO_CPF_VALIDO);

        assertThatThrownBy(() -> servico.atualizar(ID_ALVO, dto))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(alvo.getCpf()).isEqualTo(CPF_VALIDO);
        verify(funcionarios, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("administrador troca o CPF cadastrado")
    void adminTrocaCpf() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        alvo.setCpf(CPF_VALIDO);
        chamadorEhAdmin();
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setCpf(OUTRO_CPF_VALIDO);

        servico.atualizar(ID_ALVO, dto);

        assertThat(alvo.getCpf()).isEqualTo(OUTRO_CPF_VALIDO);
    }

    @Test
    @DisplayName("reenviar o mesmo CPF não é troca nem conflito")
    void mesmoCpfNaoEhTroca() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        alvo.setCpf(CPF_VALIDO);
        chamadorEhRh(ID_DO_CHAMADOR);
        when(funcionarios.findByCpf(CPF_VALIDO)).thenReturn(Optional.of(alvo));
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setCpf("529.982.247-25");

        servico.atualizar(ID_ALVO, dto);

        assertThat(alvo.getCpf()).isEqualTo(CPF_VALIDO);
    }

    @Test
    @DisplayName("CPF que já é de outro funcionário é recusado na atualização")
    void atualizacaoComCpfDeOutro() {
        usuarioDoAlvo(Perfil.FUNCIONARIO);
        chamadorEhAdmin();
        Funcionario outro = funcionario(99L, "Outro");
        outro.setCpf(OUTRO_CPF_VALIDO);
        when(funcionarios.findByCpf(OUTRO_CPF_VALIDO)).thenReturn(Optional.of(outro));
        FuncionarioAtualizacaoDTO dto = new FuncionarioAtualizacaoDTO();
        dto.setCpf(OUTRO_CPF_VALIDO);

        assertThatThrownBy(() -> servico.atualizar(ID_ALVO, dto))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CPF já cadastrado.");
        assertThat(alvo.getCpf()).isNull();
    }

    @Test
    @DisplayName(
            "listar busca os usuários da página em UMA consulta (sem N+1) e mapeia o perfil de cada um")
    void listarBuscaUsuariosEmLote() {
        Funcionario a = funcionario(11L, "Ana");
        Funcionario b = funcionario(12L, "Beto");
        Funcionario c = funcionario(13L, "Caio");
        when(funcionarios.findAllComCargo(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(a, b, c)));
        Usuario ua = new Usuario();
        ua.setPerfil(Usuario.Perfil.RH);
        ua.setFuncionario(a);
        Usuario ub = new Usuario();
        ub.setPerfil(Usuario.Perfil.AUDITOR);
        ub.setFuncionario(b);
        when(usuarios.findByFuncionarioIdIn(List.of(11L, 12L, 13L))).thenReturn(List.of(ua, ub));

        var pagina = servico.listarTodos(null, 0, 50);

        assertThat(pagina.getContent())
                .extracting(r -> r.getNome() + ":" + r.getPerfil())
                .containsExactly("Ana:RH", "Beto:AUDITOR", "Caio:FUNCIONARIO");
        verify(usuarios, times(1)).findByFuncionarioIdIn(any());
        verify(usuarios, never()).findByFuncionarioId(any());
    }
}
