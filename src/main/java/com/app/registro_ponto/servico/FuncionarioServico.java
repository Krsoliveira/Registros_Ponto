package com.app.registro_ponto.servico;

import com.app.registro_ponto.dominio.CalculoDaJornada.Vigencia;
import com.app.registro_ponto.dominio.Cpf;
import com.app.registro_ponto.dominio.PadraoDeJornada;
import com.app.registro_ponto.dominio.PoliticaDeSenha;
import com.app.registro_ponto.dto.FuncionarioAtualizacaoDTO;
import com.app.registro_ponto.dto.FuncionarioDTO;
import com.app.registro_ponto.dto.FuncionarioResumoDTO;
import com.app.registro_ponto.dto.PadraoDeJornadaDTO;
import com.app.registro_ponto.dto.VinculoEmLoteDTO;
import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.SolicitacaoRecuperacaoSenha.MotivoDeEncerramento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.observabilidade.EventosDeSeguranca;
import com.app.registro_ponto.repositorio.CargoRepositorio;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import com.app.registro_ponto.servico.JornadaServico.NovaJornada;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FuncionarioServico {

    private static final Logger LOG = LoggerFactory.getLogger(FuncionarioServico.class);
    private static final int TAMANHO_MAXIMO_DO_LOTE = 200;
    private static final BigDecimal CARGA_PADRAO = BigDecimal.valueOf(44);

    /** Alteração sem usuário autenticado (carga inicial do sistema, por exemplo). */
    private static final String SEM_AUTOR = "sistema";

    private final FuncionarioRepositorio funcionarioRepositorio;
    private final CargoRepositorio cargoRepositorio;
    private final UsuarioRepositorio usuarioRepositorio;
    private final PasswordEncoder passwordEncoder;
    private final PermissaoServico permissaoServico;
    private final EstabelecimentoRepositorio estabelecimentoRepositorio;
    private final GeradorDeSenhaProvisoria geradorDeSenha;
    private final JornadaServico jornadaServico;
    private final RecuperacaoSenhaServico recuperacao;
    private final Clock relogio;

    public FuncionarioServico(
            FuncionarioRepositorio funcionarioRepositorio,
            CargoRepositorio cargoRepositorio,
            UsuarioRepositorio usuarioRepositorio,
            PasswordEncoder passwordEncoder,
            PermissaoServico permissaoServico,
            EstabelecimentoRepositorio estabelecimentoRepositorio,
            GeradorDeSenhaProvisoria geradorDeSenha,
            JornadaServico jornadaServico,
            RecuperacaoSenhaServico recuperacao,
            Clock relogio) {
        this.recuperacao = recuperacao;
        this.funcionarioRepositorio = funcionarioRepositorio;
        this.cargoRepositorio = cargoRepositorio;
        this.usuarioRepositorio = usuarioRepositorio;
        this.passwordEncoder = passwordEncoder;
        this.permissaoServico = permissaoServico;
        this.estabelecimentoRepositorio = estabelecimentoRepositorio;
        this.geradorDeSenha = geradorDeSenha;
        this.jornadaServico = jornadaServico;
        this.relogio = relogio;
    }

    @Transactional
    public FuncionarioResumoDTO cadastrar(FuncionarioDTO dto) {
        Usuario.Perfil perfil = parsePerfil(dto.getPerfil(), Usuario.Perfil.FUNCIONARIO);
        exigirAdminParaAtribuir(perfil);
        Cpf cpf = Cpf.de(dto.getCpf());
        Estabelecimento estabelecimento = buscarEstabelecimento(dto.getEstabelecimentoId());
        // Sem senha informada, o sistema gera uma aleatória (nunca a matrícula). Valida antes de
        // gravar.
        boolean senhaGerada = dto.getSenha() == null || dto.getSenha().isBlank();
        String senhaBruta = senhaGerada ? geradorDeSenha.gerar() : dto.getSenha();
        PoliticaDeSenha.validar(senhaBruta, dto.getMatricula(), dto.getMatricula());
        PadraoDeJornada padrao = paraDominio(dto.getPadraoDeJornada());
        BigDecimal carga = cargaDoCadastro(dto.getCargaHorariaSemanal(), padrao);
        if (funcionarioRepositorio.existsByMatricula(dto.getMatricula())) {
            throw new IllegalArgumentException("Matrícula já cadastrada.");
        }
        if (usuarioRepositorio.existsByLogin(dto.getMatricula())) {
            throw new IllegalArgumentException("Login já em uso.");
        }

        if (funcionarioRepositorio.existsByCpf(cpf.digitos())) {
            throw new IllegalArgumentException("CPF já cadastrado.");
        }

        Funcionario f = new Funcionario();
        f.setMatricula(dto.getMatricula());
        f.setCpf(cpf.digitos());
        f.setEstabelecimento(estabelecimento);
        f.setNome(dto.getNome());
        f.setTurno(
                dto.getTurno() != null && !dto.getTurno().isBlank() ? dto.getTurno() : "Comercial");
        f.setCargaHorariaSemanal(carga);
        f.setPrimeiroDiaDeTrabalho(
                jornadaServico.validarPrimeiroDia(dto.getPrimeiroDiaDeTrabalho(), true));
        if (dto.getCargoId() != null) {
            Cargo cargo =
                    cargoRepositorio
                            .findById(dto.getCargoId())
                            .orElseThrow(
                                    () -> new IllegalArgumentException("Cargo não encontrado."));
            exigirCargoAtivoSeFoiTrocado(f, cargo);
            f.setCargo(cargo);
        } else {
            f.setCargo(null);
        }
        f = gravarFuncionario(f);
        jornadaServico.registrarInicial(f, carga, padrao, quemAltera());

        Usuario u = new Usuario();
        u.setLogin(dto.getMatricula());
        u.definirSenha(passwordEncoder.encode(senhaBruta), true, Instant.now(relogio));
        u.setPerfil(perfil);
        u.setFuncionario(f);
        u.setAtivo(true);
        usuarioRepositorio.save(u);

        FuncionarioResumoDTO resumo = toResumo(f, u);
        if (senhaGerada) {
            resumo.setSenhaProvisoria(senhaBruta);
        }
        return resumo;
    }

    @Transactional
    public FuncionarioResumoDTO atualizar(Long id, FuncionarioAtualizacaoDTO dto) {
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        Usuario u =
                usuarioRepositorio
                        .findByFuncionarioId(f.getId())
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Usuário de login não encontrado para este funcionário."));
        exigirAdminSeAlvoForAdmin(u);
        if (dto.getPerfil() != null && !dto.getPerfil().isBlank()) {
            exigirAdminParaTrocarPerfil(u.getPerfil(), parsePerfil(dto.getPerfil(), u.getPerfil()));
            exigirAdminParaMudarOProprioPerfil(f);
        }
        if (dto.getNovaSenha() != null && !dto.getNovaSenha().isBlank()) {
            exigirAdminParaDefinirSenhaDeRh(u);
        }
        if (deixaDeSerAdministradorAtivo(u, dto)) {
            exigirOutroAdministradorAtivo(u);
        }

        Optional<NovaJornada> novaJornada =
                jornadaServico.validarNovaJornada(
                        f,
                        dto.getCargaHorariaSemanal(),
                        paraDominio(dto.getPadraoDeJornada()),
                        Boolean.TRUE.equals(dto.getRemoverPadraoDeJornada()),
                        dto.getCargaVigenteDesde());
        Cpf novoCpf = cpfParaAtualizar(f, dto.getCpf());
        Estabelecimento novoEstabelecimento =
                dto.getEstabelecimentoId() == null
                        ? null
                        : buscarEstabelecimento(dto.getEstabelecimentoId());
        LocalDate novoPrimeiroDia =
                dto.getPrimeiroDiaDeTrabalho() == null
                        ? null
                        : jornadaServico.validarPrimeiroDia(dto.getPrimeiroDiaDeTrabalho(), false);

        if (dto.getNome() != null && !dto.getNome().isBlank()) {
            f.setNome(dto.getNome().trim());
        }
        if (dto.getTurno() != null && !dto.getTurno().isBlank()) {
            f.setTurno(dto.getTurno().trim());
        }
        if (novoPrimeiroDia != null) {
            f.setPrimeiroDiaDeTrabalho(novoPrimeiroDia);
        }

        if (novaJornada.isPresent()) {
            registrarJornada(f, novaJornada.get());
        }

        if (Boolean.TRUE.equals(dto.getRemoverCargo())) {
            f.setCargo(null);
        } else if (dto.getCargoId() != null) {
            Cargo cargo =
                    cargoRepositorio
                            .findById(dto.getCargoId())
                            .orElseThrow(
                                    () -> new IllegalArgumentException("Cargo não encontrado."));
            exigirCargoAtivoSeFoiTrocado(f, cargo);
            f.setCargo(cargo);
        }

        if (novoCpf != null) {
            f.setCpf(novoCpf.digitos());
        }
        if (novoEstabelecimento != null) {
            f.setEstabelecimento(novoEstabelecimento);
        }

        if (dto.getAtivo() != null) {
            aplicarAtivo(f, dto.getAtivo());
        }

        if (dto.getPerfil() != null && !dto.getPerfil().isBlank()) {
            u.setPerfil(parsePerfil(dto.getPerfil(), u.getPerfil()));
            usuarioRepositorio.save(u);
        }

        if (dto.getNovaSenha() != null && !dto.getNovaSenha().isBlank()) {
            redefinirSenha(f, dto.getNovaSenha().trim());
            u = usuarioRepositorio.findByFuncionarioId(f.getId()).orElse(u);
        }

        f = gravarFuncionario(f);
        return toResumo(f, u);
    }

    /**
     * Vincula os funcionários ao estabelecimento em uma transação só: se um id não existir ou o
     * alvo for um administrador que o chamador não pode alterar, ninguém é vinculado.
     */
    @Transactional
    public List<FuncionarioResumoDTO> vincularEstabelecimentoEmLote(VinculoEmLoteDTO dto) {
        List<Long> ids = idsDoLote(dto);
        Estabelecimento estabelecimento = buscarEstabelecimento(dto.getEstabelecimentoId());
        if (estabelecimento == null || !estabelecimento.isAtivo()) {
            throw new IllegalArgumentException("Informe um estabelecimento ativo.");
        }
        List<Funcionario> alvos = funcionarioRepositorio.findAllById(ids);
        if (alvos.size() != ids.size()) {
            throw new IllegalArgumentException("Há funcionário não encontrado na lista.");
        }
        Map<Long, Usuario> usuarios =
                usuarioRepositorio.findByFuncionarioIdIn(ids).stream()
                        .collect(Collectors.toMap(u -> u.getFuncionario().getId(), u -> u));
        alvos.forEach(f -> exigirAdminSeAlvoForAdmin(usuarios.get(f.getId())));
        alvos.forEach(f -> f.setEstabelecimento(estabelecimento));
        Map<Long, List<Vigencia>> vigencias = jornadaServico.vigenciasDe(alvos);
        return funcionarioRepositorio.saveAllAndFlush(alvos).stream()
                .map(f -> toResumo(f, usuarios.get(f.getId()), vigencias.get(f.getId())))
                .toList();
    }

    private static List<Long> idsDoLote(VinculoEmLoteDTO dto) {
        List<Long> ids = dto.getFuncionarioIds();
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("Selecione ao menos um funcionário.");
        }
        if (ids.size() > TAMANHO_MAXIMO_DO_LOTE) {
            throw new IllegalArgumentException(
                    "Máximo de " + TAMANHO_MAXIMO_DO_LOTE + " funcionários por vez.");
        }
        if (ids.contains(null) || new HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("Lista de funcionários inválida.");
        }
        return ids;
    }

    @Transactional
    public FuncionarioResumoDTO desativar(Long id) {
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        Usuario alvo = usuarioDe(f);
        exigirAdminSeAlvoForAdmin(alvo);
        exigirOutroAdministradorAtivo(alvo);
        aplicarAtivo(f, false);
        f = funcionarioRepositorio.save(f);
        return toResumo(f);
    }

    @Transactional
    public FuncionarioResumoDTO ativar(Long id) {
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        exigirAdminSeAlvoForAdmin(usuarioDe(f));
        aplicarAtivo(f, true);
        f = funcionarioRepositorio.save(f);
        return toResumo(f);
    }

    /**
     * Gera uma senha provisória aleatória (a mesma do cadastro) e devolve o texto uma única vez,
     * para o RH entregar à pessoa. Encerra o pedido "Esqueci minha senha", se houver.
     */
    @Transactional
    public String gerarSenhaProvisoria(Long id) {
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        Usuario alvo = usuarioDe(f);
        exigirAdminSeAlvoForAdmin(alvo);
        exigirAdminParaDefinirSenhaDeRh(alvo);
        String senha = geradorDeSenha.gerar();
        redefinirSenha(f, senha);
        return senha;
    }

    @Transactional
    public void redefinirSenha(Long id, String novaSenha) {
        if (novaSenha == null || novaSenha.isBlank()) {
            throw new IllegalArgumentException("Informe a nova senha.");
        }
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        Usuario alvo = usuarioDe(f);
        exigirAdminSeAlvoForAdmin(alvo);
        exigirAdminParaDefinirSenhaDeRh(alvo);
        redefinirSenha(f, novaSenha.trim());
    }

    private void aplicarAtivo(Funcionario f, boolean ativo) {
        f.setAtivo(ativo);
        usuarioRepositorio
                .findByFuncionarioId(f.getId())
                .ifPresent(u -> {
                    u.setAtivo(ativo);
                    usuarioRepositorio.save(u);
                });
    }

    private void redefinirSenha(Funcionario f, String novaSenha) {
        Usuario u =
                usuarioRepositorio
                        .findByFuncionarioId(f.getId())
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Usuário de login não encontrado para este funcionário."));
        PoliticaDeSenha.validar(novaSenha, u.getLogin(), f.getMatricula());
        // Definida por outra pessoa: continua provisória e derruba os tokens que a conta já tinha.
        u.definirSenha(passwordEncoder.encode(novaSenha), true, Instant.now(relogio));
        usuarioRepositorio.save(u);
        Usuario autor = permissaoServico.usuarioAtual().orElse(null);
        EventosDeSeguranca.senhaDefinidaPeloRh(u.getId(), autor == null ? null : autor.getId());
        recuperacao.encerrarPendenteDe(
                u.getId(), MotivoDeEncerramento.SENHA_REDEFINIDA_PELO_RH, autor);
    }

    /**
     * Uma página de funcionários por nome. Os usuários (perfil) vêm em UMA consulta para a página
     * inteira, não uma por funcionário.
     */
    @Transactional(readOnly = true)
    public Page<FuncionarioResumoDTO> listarTodos(int pagina, int tamanho) {
        Page<Funcionario> encontrados =
                funcionarioRepositorio.findAllComCargo(
                        PaginacaoDaApi.pedido(pagina, tamanho, Sort.by("nome").ascending()));
        List<Long> ids = encontrados.getContent().stream().map(Funcionario::getId).toList();
        Map<Long, Usuario> usuarios =
                ids.isEmpty()
                        ? Map.of()
                        : usuarioRepositorio.findByFuncionarioIdIn(ids).stream()
                                .collect(Collectors.toMap(u -> u.getFuncionario().getId(), u -> u));
        Map<Long, List<Vigencia>> vigencias =
                ids.isEmpty() ? Map.of() : jornadaServico.vigenciasDe(encontrados.getContent());
        return encontrados.map(f -> toResumo(f, usuarios.get(f.getId()), vigencias.get(f.getId())));
    }

    public FuncionarioResumoDTO buscarPorId(Long id) {
        Funcionario f =
                funcionarioRepositorio
                        .findById(id)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Funcionário não encontrado."));
        return toResumo(f);
    }

    public Funcionario buscarPorMatricula(String matricula) {
        return funcionarioRepositorio
                .findByMatricula(matricula)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    private FuncionarioResumoDTO toResumo(Funcionario f) {
        Usuario u = usuarioRepositorio.findByFuncionarioId(f.getId()).orElse(null);
        return toResumo(f, u);
    }

    private FuncionarioResumoDTO toResumo(Funcionario f, Usuario u) {
        return toResumo(f, u, jornadaServico.vigenciasDe(f));
    }

    private FuncionarioResumoDTO toResumo(Funcionario f, Usuario u, List<Vigencia> vigencias) {
        Usuario.Perfil perfil = u == null ? Usuario.Perfil.FUNCIONARIO : u.getPerfil();
        FuncionarioResumoDTO dto = FuncionarioResumoDTO.from(f, perfil.name(), perfil.getLabel());
        dto.setCargaHorariaSemanal(jornadaServico.cargaDeHoje(vigencias));
        dto.setPadraoDeJornada(PadraoDeJornadaDTO.de(jornadaServico.padraoDeHoje(vigencias)));
        jornadaServico
                .proximaVigencia(vigencias)
                .ifPresent(v -> {
                    dto.setProximaCargaHorariaSemanal(v.cargaSemanal());
                    dto.setProximaCargaVigenteDesde(v.desde());
                    dto.setProximoPadraoDeJornada(PadraoDeJornadaDTO.de(v.padrao()));
                });
        return dto;
    }

    private void registrarJornada(Funcionario f, NovaJornada nova) {
        jornadaServico.registrarNovaJornada(f, nova, quemAltera());
        // A coluna do cadastro acompanha a carga de hoje; uma carga futura só vale na data.
        if (nova.desde().equals(LocalDate.now(relogio))) {
            f.setCargaHorariaSemanal(nova.carga());
        }
    }

    private static PadraoDeJornada paraDominio(PadraoDeJornadaDTO dto) {
        return dto == null ? null : dto.paraDominio();
    }

    private static BigDecimal cargaDoCadastro(BigDecimal informada, PadraoDeJornada padrao) {
        if (padrao != null) {
            return JornadaServico.cargaDoPadrao(informada, padrao);
        }
        BigDecimal carga = informada != null ? informada : CARGA_PADRAO;
        JornadaServico.validarCarga(carga);
        return carga;
    }

    /** Login de quem faz a alteração, guardado no histórico da carga. */
    private String quemAltera() {
        return permissaoServico.usuarioAtual().map(Usuario::getLogin).orElse(SEM_AUTOR);
    }

    private Estabelecimento buscarEstabelecimento(Long id) {
        if (id == null) {
            return null;
        }
        return estabelecimentoRepositorio
                .findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Estabelecimento não encontrado."));
    }

    /**
     * CPF informado na atualização, já validado e conferido. Devolve nulo se nada foi informado.
     * Quem já tem CPF só o troca se for ADMIN: é o dado que identifica o trabalhador nas marcações.
     */
    private Cpf cpfParaAtualizar(Funcionario f, String informado) {
        if (informado == null || informado.isBlank()) {
            return null;
        }
        Cpf cpf = Cpf.de(informado);
        boolean ehTroca = f.getCpf() != null && !f.getCpf().equals(cpf.digitos());
        if (ehTroca && !permissaoServico.ehAdmin()) {
            negar("alterar o CPF já cadastrado");
        }
        boolean emUsoPorOutro =
                funcionarioRepositorio
                        .findByCpf(cpf.digitos())
                        .filter(outro -> !outro.getId().equals(f.getId()))
                        .isPresent();
        if (emUsoPorOutro) {
            throw new IllegalArgumentException("CPF já cadastrado.");
        }
        return cpf;
    }

    /**
     * Grava já e traduz a violação de unicidade (corrida entre duas requisições) em erro de
     * negócio.
     */
    private Funcionario gravarFuncionario(Funcionario f) {
        try {
            return funcionarioRepositorio.saveAndFlush(f);
        } catch (DataIntegrityViolationException e) {
            LOG.warn("Cadastro recusado por violação de unicidade (matrícula ou CPF)");
            throw new IllegalArgumentException("Matrícula ou CPF já cadastrado.");
        }
    }

    /** Cargo desativado não é escolhido de novo, mas quem já o tem continua com ele. */
    private static void exigirCargoAtivoSeFoiTrocado(Funcionario f, Cargo escolhido) {
        boolean jaEraDele = f.getCargo() != null && escolhido.getId().equals(f.getCargo().getId());
        if (!escolhido.isAtivo() && !jaEraDele) {
            throw new IllegalArgumentException("Este cargo está desativado. Escolha outro.");
        }
    }

    private Usuario usuarioDe(Funcionario f) {
        return usuarioRepositorio.findByFuncionarioId(f.getId()).orElse(null);
    }

    /**
     * Só um administrador altera, desativa ou redefine a senha de outro administrador ou de um
     * auditor (quem audita não pode ser mexido por quem tem só o cadastro).
     */
    private void exigirAdminSeAlvoForAdmin(Usuario alvo) {
        if (alvo == null || permissaoServico.ehAdmin()) {
            return;
        }
        if (alvo.getPerfil() == Usuario.Perfil.ADMIN) {
            negar("alterar um usuário administrador");
        }
        if (alvo.getPerfil() == Usuario.Perfil.AUDITOR) {
            negar("alterar um usuário auditor");
        }
    }

    /** A atualização desativa o administrador ou troca o perfil dele por outro. */
    private boolean deixaDeSerAdministradorAtivo(Usuario alvo, FuncionarioAtualizacaoDTO dto) {
        boolean desativa = Boolean.FALSE.equals(dto.getAtivo());
        boolean rebaixa =
                dto.getPerfil() != null
                        && !dto.getPerfil().isBlank()
                        && parsePerfil(dto.getPerfil(), alvo.getPerfil()) != Usuario.Perfil.ADMIN;
        return desativa || rebaixa;
    }

    /**
     * Antes de desativar ou rebaixar um administrador ativo, confere (com as linhas bloqueadas) que
     * sobra outro. Quem não é administrador ativo passa direto.
     */
    private void exigirOutroAdministradorAtivo(Usuario alvo) {
        if (alvo == null || alvo.getPerfil() != Usuario.Perfil.ADMIN || !alvo.isAtivo()) {
            return;
        }
        boolean haOutro =
                usuarioRepositorio.administradoresAtivosBloqueados().stream()
                        .anyMatch(admin -> !admin.getId().equals(alvo.getId()));
        if (!haOutro) {
            LOG.warn("Recusado: desativar ou rebaixar o último administrador ativo");
            throw new UltimoAdministradorException();
        }
    }

    /**
     * Quem define a senha de uma conta RH pode usá-la, e o RH trata marcações: só um administrador
     * define.
     */
    private void exigirAdminParaDefinirSenhaDeRh(Usuario alvo) {
        if (alvo != null && alvo.getPerfil() == Usuario.Perfil.RH && !permissaoServico.ehAdmin()) {
            negar("redefinir a senha de uma conta RH");
        }
    }

    /**
     * Sair do perfil RH também é do administrador: rebaixar a conta e redefinir a senha em seguida
     * contornaria a regra acima. Reenviar o perfil atual não é uma troca.
     */
    private void exigirAdminParaTrocarPerfil(Usuario.Perfil atual, Usuario.Perfil novo) {
        if (atual == novo) {
            return;
        }
        exigirAdminParaAtribuir(novo);
        if (atual == Usuario.Perfil.RH && !permissaoServico.ehAdmin()) {
            negar("alterar o perfil de uma conta RH");
        }
    }

    /** Só um administrador concede os perfis ADMIN, AUDITOR e RH. */
    private void exigirAdminParaAtribuir(Usuario.Perfil perfil) {
        if (permissaoServico.ehAdmin()) {
            return;
        }
        if (perfil == Usuario.Perfil.ADMIN) {
            negar("atribuir o perfil de administrador");
        }
        if (perfil == Usuario.Perfil.AUDITOR) {
            negar("atribuir o perfil de auditor");
        }
        if (perfil == Usuario.Perfil.RH) {
            negar("atribuir o perfil de RH");
        }
    }

    /** Quem tem o CRUD sem ser administrador não muda o próprio perfil. */
    private void exigirAdminParaMudarOProprioPerfil(Funcionario alvo) {
        boolean ehOProprio =
                permissaoServico
                        .usuarioAtual()
                        .map(Usuario::getFuncionario)
                        .map(Funcionario::getId)
                        .filter(alvo.getId()::equals)
                        .isPresent();
        if (ehOProprio && !permissaoServico.ehAdmin()) {
            negar("alterar o próprio perfil");
        }
    }

    private static void negar(String acao) {
        LOG.warn("Ação negada por falta de permissão: {}", acao);
        throw new AccessDeniedException("Somente administradores podem " + acao + ".");
    }

    private Usuario.Perfil parsePerfil(String codigo, Usuario.Perfil padrao) {
        if (codigo == null || codigo.isBlank()) return padrao;
        try {
            return Usuario.Perfil.valueOf(codigo.trim().toUpperCase());
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Perfil inválido. Use ADMIN, RH, FUNCIONARIO ou AUDITOR.");
        }
    }
}
