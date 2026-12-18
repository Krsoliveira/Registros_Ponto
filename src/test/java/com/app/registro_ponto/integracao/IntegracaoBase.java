package com.app.registro_ponto.integracao;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.observabilidade.FiltroDeRequisicao;
import com.app.registro_ponto.repositorio.EstabelecimentoRepositorio;
import com.app.registro_ponto.repositorio.FuncionarioRepositorio;
import com.app.registro_ponto.repositorio.UsuarioRepositorio;
import jakarta.servlet.Filter;
import java.time.Clock;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Base dos testes de integração: aplicação inteira, cadeia de segurança real e PostgreSQL de
 * verdade. Todas as subclasses compartilham a mesma configuração para o Spring reaproveitar o
 * contexto (e o contêiner).
 */
@SpringBootTest
@Import(PostgresTestConfig.class)
abstract class IntegracaoBase {

    protected static final String SENHA = "Senha-de-teste-1";
    private static final Pattern TOKEN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");
    private static final AtomicInteger SEQUENCIA = new AtomicInteger();
    private static Long estabelecimentoPadraoId;

    @Autowired private Clock relogio;

    @Autowired private WebApplicationContext contexto;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter cadeiaDeSeguranca;

    @Autowired private FiltroDeRequisicao filtroDeRequisicao;
    @Autowired private PasswordEncoder codificador;
    @Autowired protected UsuarioRepositorio usuarios;
    @Autowired protected FuncionarioRepositorio funcionarios;
    @Autowired protected EstabelecimentoRepositorio estabelecimentos;

    protected MockMvc mvc;

    @Autowired private javax.sql.DataSource fonteDaAplicacao;

    /**
     * Uma marcação de hoje para o funcionário, direto no banco: rápido, com NSR e hash de mentira,
     * para testes de volume e de paginação que não dependem da regra de marcação.
     */
    protected void semearMarcacao(Funcionario f, Estabelecimento est, String tipo) {
        org.springframework.jdbc.core.JdbcTemplate banco =
                new org.springframework.jdbc.core.JdbcTemplate(fonteDaAplicacao);
        long nsr =
                banco.queryForObject(
                        "SELECT COALESCE(MAX(nsr), 0) + 1 FROM registros_ponto WHERE estabelecimento_id = ?",
                        Long.class,
                        est.getId());
        banco.update(
                "INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao, nsr,"
                        + " estabelecimento_id, cpf, instante_marcacao, instante_gravacao, fuso_minutos,"
                        + " hash, hash_anterior, versao_hash, origem)"
                        + " SELECT ?, (t.i AT TIME ZONE 'UTC') + make_interval(mins => -180), ?, ?, ?, ?,"
                        + " t.i, t.i, -180, repeat('a', 64), repeat('0', 64), 1, 'NOVA'"
                        + " FROM (SELECT date_trunc('microseconds', now()) AS i) t",
                f.getId(),
                tipo,
                nsr,
                est.getId(),
                f.getCpf());
    }

    /**
     * Uma marcação num dia e hora locais escolhidos (fuso de São Paulo, -03:00 o ano todo), direto
     * no banco, para os testes de marcação incompleta. {@code diasAtras} 0 é hoje.
     */
    protected void semearMarcacaoEm(
            Funcionario f, Estabelecimento est, String tipo, int diasAtras, String horaLocal) {
        org.springframework.jdbc.core.JdbcTemplate banco =
                new org.springframework.jdbc.core.JdbcTemplate(fonteDaAplicacao);
        long nsr =
                banco.queryForObject(
                        "SELECT COALESCE(MAX(nsr), 0) + 1 FROM registros_ponto WHERE estabelecimento_id = ?",
                        Long.class,
                        est.getId());
        java.time.ZoneId zona = java.time.ZoneId.of("America/Sao_Paulo");
        java.time.Instant instante =
                java.time.LocalDate.now(zona)
                        .minusDays(diasAtras)
                        .atTime(java.time.LocalTime.parse(horaLocal))
                        .atZone(zona)
                        .toInstant();
        banco.update(
                "INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao, nsr,"
                        + " estabelecimento_id, cpf, instante_marcacao, instante_gravacao, fuso_minutos,"
                        + " hash, hash_anterior, versao_hash, origem)"
                        + " SELECT ?, (t.i AT TIME ZONE 'UTC') + make_interval(mins => -180), ?, ?, ?, ?,"
                        + " t.i, t.i, -180, repeat('a', 64), repeat('0', 64), 1, 'NOVA'"
                        + " FROM (SELECT CAST(? AS timestamptz) AS i) t",
                f.getId(),
                tipo,
                nsr,
                est.getId(),
                f.getCpf(),
                java.sql.Timestamp.from(instante));
        // O contador do estabelecimento acompanha o NSR gravado, como na aplicação; sem isso a
        // próxima marcação de verdade repetiria o NSR e quebraria o índice único.
        banco.update(
                "UPDATE estabelecimentos SET nsr_atual = GREATEST(nsr_atual, ?) WHERE id = ?",
                nsr,
                est.getId());
    }

    @BeforeEach
    void montarMockMvc() {
        mvc =
                MockMvcBuilders.webAppContextSetup(contexto)
                        .addFilters(filtroDeRequisicao, cadeiaDeSeguranca)
                        .build();
    }

    /** Cria funcionário e usuário com matrícula própria, para nenhum teste depender de outro. */
    protected Usuario criarUsuario(Perfil perfil) {
        return criarUsuarioCom(perfil, CpfsDeTeste.proximo(), estabelecimentoPadrao());
    }

    protected Usuario criarUsuario(Perfil perfil, Estabelecimento estabelecimento) {
        return criarUsuarioCom(perfil, CpfsDeTeste.proximo(), estabelecimento);
    }

    /** Funcionário como os anteriores à T3: sem CPF e sem estabelecimento, que ainda não marca. */
    protected Usuario criarUsuarioSemCpf(Perfil perfil) {
        return criarUsuarioCom(perfil, null, null);
    }

    protected Usuario criarUsuarioSemEstabelecimento(Perfil perfil) {
        return criarUsuarioCom(perfil, CpfsDeTeste.proximo(), null);
    }

    private Usuario criarUsuarioCom(Perfil perfil, String cpf, Estabelecimento estabelecimento) {
        String matricula = "IT" + SEQUENCIA.incrementAndGet();
        Funcionario novo = new Funcionario(matricula, "Teste " + matricula, "Comercial", 40);
        novo.setCpf(cpf);
        novo.setEstabelecimento(estabelecimento);
        novo.setPrimeiroDiaDeTrabalho(LocalDate.now(relogio));
        Funcionario f = funcionarios.save(novo);
        Usuario u = new Usuario();
        u.setLogin(matricula);
        u.setSenha(codificador.encode(SENHA));
        u.setPerfil(perfil);
        u.setFuncionario(f);
        u.setAtivo(true);
        // Os usuários dos testes já trocaram a senha; os que testam a troca são criados à parte.
        u.setSenhaProvisoria(false);
        return usuarios.save(u);
    }

    /** Estabelecimento novo, com NSR zerado, para o teste controlar a sequência. */
    protected Estabelecimento criarEstabelecimento() {
        Estabelecimento e = new Estabelecimento();
        e.setNome("Estabelecimento de teste");
        e.setDocumento(CnpjsDeTeste.proximo());
        e.setFuso("America/Sao_Paulo");
        return estabelecimentos.save(e);
    }

    /** Um estabelecimento compartilhado pelos testes que só precisam de um funcionário completo. */
    protected synchronized Estabelecimento estabelecimentoPadrao() {
        // Cada contexto com propriedades próprias tem o próprio banco: o id guardado pode ser de
        // outro.
        if (estabelecimentoPadraoId == null
                || !estabelecimentos.existsById(estabelecimentoPadraoId)) {
            estabelecimentoPadraoId = criarEstabelecimento().getId();
        }
        return estabelecimentos.findById(estabelecimentoPadraoId).orElseThrow();
    }

    protected String entrar(Usuario usuario) throws Exception {
        String corpo =
                mvc.perform(
                                post("/api/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(credenciais(usuario.getLogin(), SENHA)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Matcher m = TOKEN.matcher(corpo);
        if (!m.find()) {
            throw new IllegalStateException("Login não devolveu token: " + corpo);
        }
        return m.group(1);
    }

    protected static String credenciais(String login, String senha) {
        return "{\"login\":\"%s\",\"senha\":\"%s\"}".formatted(login, senha);
    }

    protected ResultActions consultar(String token, String caminho) throws Exception {
        return mvc.perform(comToken(get(caminho), token));
    }

    protected ResultActions enviar(String token, String caminho, String json) throws Exception {
        return mvc.perform(
                comToken(post(caminho), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    protected ResultActions substituir(String token, String caminho, String json) throws Exception {
        return mvc.perform(
                comToken(put(caminho), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    protected ResultActions alterar(String token, String caminho, String json) throws Exception {
        return mvc.perform(
                comToken(patch(caminho), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    protected ResultActions alterar(String token, String caminho) throws Exception {
        return mvc.perform(comToken(patch(caminho), token));
    }

    protected static MockHttpServletRequestBuilder comToken(
            MockHttpServletRequestBuilder req, String token) {
        return token == null ? req : req.header("Authorization", "Bearer " + token);
    }

    protected ResultActions baterPonto(String token, String tipo) throws Exception {
        return enviar(token, "/api/ponto/bater", "{\"tipoMarcacao\":\"%s\"}".formatted(tipo));
    }

    /** Aceita 401 ou 403: o que importa é o acesso negado, não qual dos dois a API escolhe. */
    protected static void exigirNegado(ResultActions resposta) throws Exception {
        int status = resposta.andReturn().getResponse().getStatus();
        if (status != 401 && status != 403) {
            throw new AssertionError("Esperava acesso negado (401/403), veio " + status);
        }
    }
}
