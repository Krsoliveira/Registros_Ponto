package com.app.registro_ponto.servico;

import com.app.registro_ponto.dto.FuncionarioAtualizacaoDTO;
import com.app.registro_ponto.dto.FuncionarioDTO;
import com.app.registro_ponto.dto.FuncionarioResumoDTO;
import com.app.registro_ponto.modelo.Cargo;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.CargoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class FuncionarioServico {

    private final FuncionarioRepositorio funcionarioRepositorio;
    private final CargoRepositorio cargoRepositorio;
    private final UsuarioRepositorio usuarioRepositorio;
    private final PasswordEncoder passwordEncoder;

    public FuncionarioServico(FuncionarioRepositorio funcionarioRepositorio,
                               CargoRepositorio cargoRepositorio,
                               UsuarioRepositorio usuarioRepositorio,
                               PasswordEncoder passwordEncoder) {
        this.funcionarioRepositorio = funcionarioRepositorio;
        this.cargoRepositorio = cargoRepositorio;
        this.usuarioRepositorio = usuarioRepositorio;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public FuncionarioResumoDTO cadastrar(FuncionarioDTO dto) {
        if (funcionarioRepositorio.existsByMatricula(dto.getMatricula())) {
            throw new IllegalArgumentException("Matrícula já cadastrada.");
        }
        if (usuarioRepositorio.existsByLogin(dto.getMatricula())) {
            throw new IllegalArgumentException("Login já em uso.");
        }

        Funcionario f = new Funcionario();
        f.setMatricula(dto.getMatricula());
        f.setNome(dto.getNome());
        f.setTurno(dto.getTurno() != null && !dto.getTurno().isBlank() ? dto.getTurno() : "Comercial");
        f.setCargaHorariaSemanal(dto.getCargaHorariaSemanal() != null ? dto.getCargaHorariaSemanal() : 44);
        if (dto.getCargoId() != null) {
            Cargo cargo = cargoRepositorio.findById(dto.getCargoId())
                    .orElseThrow(() -> new IllegalArgumentException("Cargo não encontrado."));
            f.setCargo(cargo);
        } else {
            f.setCargo(null);
        }
        f = funcionarioRepositorio.save(f);

        String senhaBruta = (dto.getSenha() != null && !dto.getSenha().isBlank())
                ? dto.getSenha() : dto.getMatricula();

        Usuario.Perfil perfil = parsePerfil(dto.getPerfil(), Usuario.Perfil.FUNCIONARIO);

        Usuario u = new Usuario();
        u.setLogin(dto.getMatricula());
        u.setSenha(passwordEncoder.encode(senhaBruta));
        u.setPerfil(perfil);
        u.setFuncionario(f);
        u.setAtivo(true);
        usuarioRepositorio.save(u);

        return toResumo(f, u);
    }

    @Transactional
    public FuncionarioResumoDTO atualizar(Long id, FuncionarioAtualizacaoDTO dto) {
        Funcionario f = funcionarioRepositorio.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));

        if (dto.getNome() != null && !dto.getNome().isBlank()) {
            f.setNome(dto.getNome().trim());
        }
        if (dto.getTurno() != null && !dto.getTurno().isBlank()) {
            f.setTurno(dto.getTurno().trim());
        }
        if (dto.getCargaHorariaSemanal() != null) {
            if (dto.getCargaHorariaSemanal() < 1 || dto.getCargaHorariaSemanal() > 60) {
                throw new IllegalArgumentException("Carga horária deve ser entre 1 e 60 horas.");
            }
            f.setCargaHorariaSemanal(dto.getCargaHorariaSemanal());
        }

        if (Boolean.TRUE.equals(dto.getRemoverCargo())) {
            f.setCargo(null);
        } else if (dto.getCargoId() != null) {
            Cargo cargo = cargoRepositorio.findById(dto.getCargoId())
                    .orElseThrow(() -> new IllegalArgumentException("Cargo não encontrado."));
            f.setCargo(cargo);
        }

        if (dto.getAtivo() != null) {
            aplicarAtivo(f, dto.getAtivo());
        }

        Usuario u = usuarioRepositorio.findByFuncionarioId(f.getId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Usuário de login não encontrado para este funcionário."));

        if (dto.getPerfil() != null && !dto.getPerfil().isBlank()) {
            u.setPerfil(parsePerfil(dto.getPerfil(), u.getPerfil()));
            usuarioRepositorio.save(u);
        }

        if (dto.getNovaSenha() != null && !dto.getNovaSenha().isBlank()) {
            redefinirSenha(f, dto.getNovaSenha().trim());
            u = usuarioRepositorio.findByFuncionarioId(f.getId()).orElse(u);
        }

        f = funcionarioRepositorio.save(f);
        return toResumo(f, u);
    }

    @Transactional
    public FuncionarioResumoDTO desativar(Long id) {
        Funcionario f = funcionarioRepositorio.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        aplicarAtivo(f, false);
        f = funcionarioRepositorio.save(f);
        return toResumo(f);
    }

    @Transactional
    public FuncionarioResumoDTO ativar(Long id) {
        Funcionario f = funcionarioRepositorio.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        aplicarAtivo(f, true);
        f = funcionarioRepositorio.save(f);
        return toResumo(f);
    }

    @Transactional
    public void redefinirSenha(Long id, String novaSenha) {
        if (novaSenha == null || novaSenha.isBlank()) {
            throw new IllegalArgumentException("Informe a nova senha.");
        }
        Funcionario f = funcionarioRepositorio.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        redefinirSenha(f, novaSenha.trim());
    }

    private void aplicarAtivo(Funcionario f, boolean ativo) {
        f.setAtivo(ativo);
        usuarioRepositorio.findByFuncionarioId(f.getId()).ifPresent(u -> {
            u.setAtivo(ativo);
            usuarioRepositorio.save(u);
        });
    }

    private void redefinirSenha(Funcionario f, String novaSenha) {
        Usuario u = usuarioRepositorio.findByFuncionarioId(f.getId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Usuário de login não encontrado para este funcionário."));
        u.setSenha(passwordEncoder.encode(novaSenha));
        usuarioRepositorio.save(u);
    }

    public List<FuncionarioResumoDTO> listarTodos() {
        return funcionarioRepositorio.findAllComCargo().stream()
                .map(this::toResumo)
                .collect(Collectors.toList());
    }

    public FuncionarioResumoDTO buscarPorId(Long id) {
        Funcionario f = funcionarioRepositorio.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
        return toResumo(f);
    }

    public Funcionario buscarPorMatricula(String matricula) {
        return funcionarioRepositorio.findByMatricula(matricula)
                .orElseThrow(() -> new IllegalArgumentException("Funcionário não encontrado."));
    }

    private FuncionarioResumoDTO toResumo(Funcionario f) {
        Usuario u = usuarioRepositorio.findByFuncionarioId(f.getId()).orElse(null);
        return toResumo(f, u);
    }

    private FuncionarioResumoDTO toResumo(Funcionario f, Usuario u) {
        if (u == null) {
            return FuncionarioResumoDTO.from(f, Usuario.Perfil.FUNCIONARIO.name(),
                    Usuario.Perfil.FUNCIONARIO.getLabel());
        }
        return FuncionarioResumoDTO.from(f, u.getPerfil().name(), u.getPerfil().getLabel());
    }

    private Usuario.Perfil parsePerfil(String codigo, Usuario.Perfil padrao) {
        if (codigo == null || codigo.isBlank()) return padrao;
        try {
            return Usuario.Perfil.valueOf(codigo.trim().toUpperCase());
        } catch (Exception e) {
            throw new IllegalArgumentException("Perfil inválido. Use ADMIN, RH ou FUNCIONARIO.");
        }
    }
}
