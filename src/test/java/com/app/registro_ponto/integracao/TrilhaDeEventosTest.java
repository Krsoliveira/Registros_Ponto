package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.TrilhaServico;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** T6a: a trilha de eventos é de só inserção e grava junto com a operação que a motivou. */
class TrilhaDeEventosTest extends IntegracaoBase {

    private static final String SEM_PERMISSAO = "permission denied";
    private static final String GATILHO = "imutavel";

    @Autowired private TrilhaServico trilha;
    @Autowired private PlatformTransactionManager transacoes;
    @Autowired private DataSource dataSource;
    @Autowired private ConexaoDoDono dono;

    private JdbcTemplate comoAplicacao() {
        return new JdbcTemplate(dataSource);
    }

    private void emTransacao(Runnable acao) {
        new TransactionTemplate(transacoes).executeWithoutResult(status -> acao.run());
    }

    private long contar(String marca) {
        return comoAplicacao()
                .queryForObject(
                        "SELECT COUNT(*) FROM evento_arp WHERE detalhe = ?", Long.class, marca);
    }

    private static String marcaUnica() {
        return "periodo=teste;id=" + UUID.randomUUID();
    }

    @Test
    @DisplayName("registrar grava quem, quando, de quem (com o CPF) e o resumo")
    void gravaOEvento() {
        Usuario ator = criarUsuario(Perfil.ADMIN);
        Funcionario afetado = criarUsuario(Perfil.FUNCIONARIO).getFuncionario();
        String marca = marcaUnica();
        Instant antes = Instant.now().minusSeconds(5);

        emTransacao(() -> trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, afetado, marca));

        Map<String, Object> linha =
                comoAplicacao().queryForMap("SELECT * FROM evento_arp WHERE detalhe = ?", marca);
        assertThat(linha.get("tipo")).isEqualTo("CONSULTA_LOCALIZACAO");
        assertThat(linha.get("ator_login")).isEqualTo(ator.getLogin());
        assertThat(((Number) linha.get("ator_usuario_id")).longValue()).isEqualTo(ator.getId());
        assertThat(((Number) linha.get("funcionario_id")).longValue()).isEqualTo(afetado.getId());
        assertThat(linha.get("cpf_afetado")).isEqualTo(afetado.getCpf());
        assertThat(((Number) linha.get("fuso_minutos")).intValue()).isEqualTo(-180);
        assertThat(((java.sql.Timestamp) linha.get("instante")).toInstant())
                .isBetween(antes, Instant.now().plusSeconds(5));
    }

    @Test
    @DisplayName("sem transação aberta, registrar falha na hora (o evento é da mesma transação)")
    void exigeTransacao() {
        Usuario ator = criarUsuario(Perfil.ADMIN);

        assertThatThrownBy(() ->
                        trilha.registrar(
                                TipoEvento.CONSULTA_LOCALIZACAO, ator, null, "sem transacao"))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("se a operação falha depois, o evento volta junto (atômico)")
    void voltaJuntoComAOperacao() {
        Usuario ator = criarUsuario(Perfil.ADMIN);
        String marca = marcaUnica();

        assertThatThrownBy(() ->
                        emTransacao(() -> {
                            trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, null, marca);
                            throw new IllegalStateException("falha depois do registro");
                        }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(contar(marca)).isZero();
    }

    @Test
    @DisplayName("evento sem afetado é permitido e fica sem CPF")
    void semAfetado() {
        Usuario ator = criarUsuario(Perfil.ADMIN);
        String marca = marcaUnica();

        emTransacao(() -> trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, null, marca));

        assertThat(
                        comoAplicacao()
                                .queryForObject(
                                        "SELECT cpf_afetado FROM evento_arp WHERE detalhe = ?",
                                        String.class,
                                        marca))
                .isNull();
    }

    @Test
    @DisplayName("detalhe vazio ou longo demais é recusado")
    void detalheInvalido() {
        Usuario ator = criarUsuario(Perfil.ADMIN);

        assertThatThrownBy(() ->
                        emTransacao(() ->
                                trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, null, " ")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        emTransacao(() ->
                                trilha.registrar(
                                        TipoEvento.CONSULTA_LOCALIZACAO,
                                        ator,
                                        null,
                                        "x".repeat(501))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── imutabilidade: permissão do papel e gatilho ─────────────

    @Test
    @DisplayName("a aplicação não altera nem apaga evento (sem permissão)")
    void aplicacaoSemPermissao() {
        Usuario ator = criarUsuario(Perfil.ADMIN);
        String marca = marcaUnica();
        emTransacao(() -> trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, null, marca));

        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        "UPDATE evento_arp SET detalhe = 'apagado' WHERE detalhe = ?",
                                        marca))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() ->
                        comoAplicacao().update("DELETE FROM evento_arp WHERE detalhe = ?", marca))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThatThrownBy(() -> comoAplicacao().execute("TRUNCATE TABLE evento_arp"))
                .rootCause()
                .hasMessageContaining(SEM_PERMISSAO);
        assertThat(contar(marca)).isEqualTo(1);
    }

    @Test
    @DisplayName("o gatilho recusa até o dono do banco")
    void donoNaoAltera() {
        Usuario ator = criarUsuario(Perfil.ADMIN);
        String marca = marcaUnica();
        emTransacao(() -> trilha.registrar(TipoEvento.CONSULTA_LOCALIZACAO, ator, null, marca));

        assertThatThrownBy(() ->
                        dono.jdbc()
                                .update(
                                        "UPDATE evento_arp SET detalhe = 'apagado' WHERE detalhe = ?",
                                        marca))
                .hasMessageContaining(GATILHO);
        assertThatThrownBy(
                        () -> dono.jdbc().update("DELETE FROM evento_arp WHERE detalhe = ?", marca))
                .hasMessageContaining(GATILHO);
        assertThatThrownBy(() -> dono.jdbc().execute("TRUNCATE TABLE evento_arp"))
                .hasMessageContaining(GATILHO);
        assertThat(contar(marca)).isEqualTo(1);
    }

    @Test
    @DisplayName("tipo de evento fora da lista é recusado pelo banco")
    void tipoInvalido() {
        Usuario ator = criarUsuario(Perfil.ADMIN);

        assertThatThrownBy(() ->
                        comoAplicacao()
                                .update(
                                        "INSERT INTO evento_arp (tipo, instante, fuso_minutos, ator_usuario_id,"
                                                + " ator_login, detalhe) VALUES ('INVENTADO', now(), -180, ?, ?, 'x')",
                                        ator.getId(),
                                        ator.getLogin()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
