package com.app.registro_ponto.config;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import com.app.registro_ponto.servico.PermissaoServico;
import java.security.SecureRandom;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DataInitializer.class);
    private static final String LOGIN_ADMIN = "admin";
    private static final int BYTES_SENHA_EFEMERA = 18;

    private final UsuarioRepositorio usuarioRepositorio;
    private final PasswordEncoder passwordEncoder;
    private final PermissaoServico permissaoServico;
    private final String senhaInicialAdmin;
    private final boolean permitirSenhaEfemera;
    private final SecureRandom random = new SecureRandom();

    public DataInitializer(
            UsuarioRepositorio usuarioRepositorio,
            PasswordEncoder passwordEncoder,
            PermissaoServico permissaoServico,
            @Value("${app.admin.senha-inicial:}") String senhaInicialAdmin,
            @Value("${app.seguranca.segredos-efemeros-permitidos:false}")
                    boolean permitirSenhaEfemera) {
        this.usuarioRepositorio = usuarioRepositorio;
        this.passwordEncoder = passwordEncoder;
        this.permissaoServico = permissaoServico;
        this.senhaInicialAdmin = senhaInicialAdmin;
        this.permitirSenhaEfemera = permitirSenhaEfemera;
    }

    @Override
    public void run(String... args) {
        if (!usuarioRepositorio.existsByLogin(LOGIN_ADMIN)) {
            criarAdmin();
        }
        permissaoServico.garantirPermissoesPadrao();
    }

    private void criarAdmin() {
        Usuario admin = new Usuario();
        admin.setLogin(LOGIN_ADMIN);
        // Senha vinda do ambiente (ou gerada): provisória, o admin a troca no primeiro acesso.
        admin.setSenha(passwordEncoder.encode(resolverSenhaInicial()));
        admin.setSenhaProvisoria(true);
        admin.setPerfil(Usuario.Perfil.ADMIN);
        usuarioRepositorio.save(admin);
        LOG.info("Usuário '{}' criado.", LOGIN_ADMIN);
    }

    private String resolverSenhaInicial() {
        if (senhaInicialAdmin != null && !senhaInicialAdmin.isBlank()) {
            return senhaInicialAdmin;
        }
        if (!permitirSenhaEfemera) {
            throw new IllegalStateException(
                    "ADMIN_SENHA_INICIAL não definida e o usuário 'admin' ainda não existe. "
                            + "Defina a variável de ambiente para criar o primeiro administrador.");
        }
        return gerarSenhaEfemera();
    }

    private String gerarSenhaEfemera() {
        byte[] bytes = new byte[BYTES_SENHA_EFEMERA];
        random.nextBytes(bytes);
        String senha = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LOG.warn(
                "ADMIN_SENHA_INICIAL não definida: senha gerada para '{}' (só dev/teste): {}",
                LOGIN_ADMIN,
                senha);
        return senha;
    }
}
