package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** V17: o banco impõe as regras da fila, mesmo se a aplicação errar. */
class RecuperacaoDeSenhaBancoTest extends IntegracaoBase {

    private static final String PEDIR =
            "INSERT INTO solicitacao_recuperacao_senha (usuario_id, solicitado_em)"
                    + " VALUES (?, now())";

    @Autowired private DataSource fonte;

    @Test
    @DisplayName(
            "o banco recusa dois pedidos pendentes do mesmo usuário, mas aceita um novo depois de encerrar")
    void umPendentePorUsuario() {
        JdbcTemplate banco = new JdbcTemplate(fonte);
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        banco.update(PEDIR, u.getId());

        assertThatThrownBy(() -> banco.update(PEDIR, u.getId()))
                .hasMessageContaining("uq_solicitacao_recuperacao_pendente_por_usuario");

        banco.update(
                "UPDATE solicitacao_recuperacao_senha SET encerrado_em = now(),"
                        + " motivo_encerramento = 'LEMBROU_A_SENHA' WHERE usuario_id = ?",
                u.getId());
        banco.update(PEDIR, u.getId());
        assertThat(
                        banco.queryForObject(
                                "SELECT count(*) FROM solicitacao_recuperacao_senha"
                                        + " WHERE usuario_id = ?",
                                Long.class,
                                u.getId()))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("o banco recusa encerramento pela metade e motivo desconhecido")
    void encerramentoCoerente() {
        JdbcTemplate banco = new JdbcTemplate(fonte);
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        banco.update(PEDIR, u.getId());

        assertThatThrownBy(() ->
                        banco.update(
                                "UPDATE solicitacao_recuperacao_senha"
                                        + " SET encerrado_em = now() WHERE usuario_id = ?",
                                u.getId()))
                .hasMessageContaining("ck_solicitacao_recuperacao_encerramento");
        assertThatThrownBy(() ->
                        banco.update(
                                "UPDATE solicitacao_recuperacao_senha SET encerrado_em ="
                                        + " now(), motivo_encerramento = 'OUTRO'"
                                        + " WHERE usuario_id = ?",
                                u.getId()))
                .hasMessageContaining("ck_solicitacao_recuperacao_motivo");
    }
}
