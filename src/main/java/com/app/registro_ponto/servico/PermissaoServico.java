package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.AtualizarPermissaoDTO;
import com.app.registro_ponto.dto.PermissaoRecursoDTO;
import com.app.registro_ponto.modelo.PermissaoPerfil;
import com.app.registro_ponto.modelo.RecursoPermissao;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.PermissaoPerfilRepositorio;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("permissaoServico")
public class PermissaoServico {

    private final PermissaoPerfilRepositorio permissaoPerfilRepositorio;

    public PermissaoServico(PermissaoPerfilRepositorio permissaoPerfilRepositorio) {
        this.permissaoPerfilRepositorio = permissaoPerfilRepositorio;
    }

    /** Usado pelo SpEL: @PreAuthorize("@permissaoServico.temRecurso('FUNCIONARIO_CRUD')") */
    public boolean temRecurso(String recursoCodigo) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Usuario usuario)) {
            return false;
        }
        RecursoPermissao recurso;
        try {
            recurso = RecursoPermissao.valueOf(recursoCodigo);
        } catch (Exception e) {
            return false;
        }
        // ADMIN sempre gerencia permissões e tem acesso pleno a CRUD por segurança operacional
        if (usuario.getPerfil() == Usuario.Perfil.ADMIN) {
            return true;
        }
        // Nenhuma configuração da matriz concede o que o recurso não aceita (o auditor é somente
        // leitura).
        if (!recurso.aceita(usuario.getPerfil())) {
            return false;
        }
        return permissaoPerfilRepositorio.existsByRecursoAndPerfilAndPermitidoTrue(
                recurso, usuario.getPerfil());
    }

    /** Usuário autenticado na requisição atual, se houver. */
    public Optional<Usuario> usuarioAtual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Usuario usuario) {
            return Optional.of(usuario);
        }
        return Optional.empty();
    }

    /** Usado pelo SpEL nas telas só de administrador (ex.: configurar permissões). */
    public boolean ehAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return false;
        }
        if (auth.getPrincipal() instanceof Usuario usuario) {
            return usuario.getPerfil() == Usuario.Perfil.ADMIN;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a ->
                        "ROLE_ADMIN".equals(a.getAuthority()) || "ADMIN".equals(a.getAuthority()));
    }

    @Transactional(readOnly = true)
    public List<String> recursosDoUsuarioAtual() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Usuario usuario)) {
            return List.of();
        }
        if (usuario.getPerfil() == Usuario.Perfil.ADMIN) {
            return Arrays.stream(RecursoPermissao.values()).map(Enum::name).toList();
        }
        if (usuario.getPerfil() == Usuario.Perfil.AUDITOR) {
            return List.of();
        }
        return permissaoPerfilRepositorio.findByPerfilAndPermitidoTrue(usuario.getPerfil()).stream()
                .map(PermissaoPerfil::getRecurso)
                .filter(recurso -> recurso.aceita(usuario.getPerfil()))
                .map(Enum::name)
                .toList();
    }

    @Transactional(readOnly = true)
    public PermissaoRecursoDTO getPermissaoRecurso(String recursoCodigo) {
        RecursoPermissao recurso = parseRecurso(recursoCodigo);
        List<String> permitidos =
                permissaoPerfilRepositorio.findByRecurso(recurso).stream()
                        .filter(PermissaoPerfil::isPermitido)
                        .map(p -> p.getPerfil().name())
                        .collect(Collectors.toList());

        // ADMIN sempre implícito na UI
        if (!permitidos.contains(Usuario.Perfil.ADMIN.name())) {
            permitidos = new ArrayList<>(permitidos);
            permitidos.add(0, Usuario.Perfil.ADMIN.name());
        }

        PermissaoRecursoDTO dto = new PermissaoRecursoDTO();
        dto.setRecurso(recurso.name());
        dto.setRecursoLabel(recurso.getLabel());
        dto.setPerfisPermitidos(permitidos);
        dto.setTodosPerfis(
                Arrays.stream(Usuario.Perfil.values())
                        .filter(recurso::aceita)
                        .map(p -> new PermissaoRecursoDTO.PerfilOpcaoDTO(p.name(), p.getLabel()))
                        .toList());
        return dto;
    }

    @Transactional
    public PermissaoRecursoDTO salvarPermissaoRecurso(
            String recursoCodigo, AtualizarPermissaoDTO req) {
        RecursoPermissao recurso = parseRecurso(recursoCodigo);
        if (req.getPerfis() == null || req.getPerfis().isEmpty()) {
            throw new IllegalArgumentException(
                    "Selecione ao menos um perfil (ADMIN é obrigatório).");
        }

        Set<Usuario.Perfil> selecionados = new HashSet<>();
        for (String codigo : req.getPerfis()) {
            try {
                selecionados.add(Usuario.Perfil.valueOf(codigo.trim().toUpperCase()));
            } catch (Exception e) {
                throw new IllegalArgumentException("Perfil inválido: " + codigo);
            }
        }
        if (selecionados.contains(Usuario.Perfil.AUDITOR)) {
            throw new IllegalArgumentException(
                    "O perfil Auditor é somente leitura e não recebe permissões de cadastro.");
        }
        if (!selecionados.stream().allMatch(recurso::aceita)) {
            throw new IllegalArgumentException("Esse perfil não pode receber essa permissão.");
        }
        // ADMIN nunca pode ser removido do CRUD de funcionários
        selecionados.add(Usuario.Perfil.ADMIN);

        for (Usuario.Perfil perfil : perfisConfiguraveis()) {
            boolean permitido = selecionados.contains(perfil);
            PermissaoPerfil row =
                    permissaoPerfilRepositorio
                            .findByRecursoAndPerfil(recurso, perfil)
                            .orElseGet(() -> new PermissaoPerfil(recurso, perfil, permitido));
            row.setPermitido(permitido);
            permissaoPerfilRepositorio.save(row);
        }

        return getPermissaoRecurso(recursoCodigo);
    }

    @Transactional
    public void garantirPermissoesPadrao() {
        for (RecursoPermissao recurso : RecursoPermissao.values()) {
            for (Usuario.Perfil perfil : perfisConfiguraveis()) {
                if (permissaoPerfilRepositorio.findByRecursoAndPerfil(recurso, perfil).isEmpty()) {
                    boolean permitido = recurso.nasceCom(perfil);
                    permissaoPerfilRepositorio.save(
                            new PermissaoPerfil(recurso, perfil, permitido));
                }
            }
        }
    }

    /** Perfis cujas permissões a matriz guarda: o auditor fica de fora (nunca recebe cadastro). */
    private static List<Usuario.Perfil> perfisConfiguraveis() {
        return Arrays.stream(Usuario.Perfil.values())
                .filter(p -> p != Usuario.Perfil.AUDITOR)
                .toList();
    }

    private RecursoPermissao parseRecurso(String codigo) {
        try {
            return RecursoPermissao.valueOf(codigo.trim().toUpperCase());
        } catch (Exception e) {
            throw new IllegalArgumentException("Recurso inválido: " + codigo);
        }
    }
}
