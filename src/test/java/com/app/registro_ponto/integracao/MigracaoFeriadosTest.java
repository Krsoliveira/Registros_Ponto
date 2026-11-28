package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** V15: as regras da tabela de feriados valem no banco, não só na aplicação. */
class MigracaoFeriadosTest extends IntegracaoBase {

    @Autowired private DataSource fonte;

    private long inserir(JdbcTemplate banco, long estabelecimentoId, String data, String tipo) {
        return banco.queryForObject(
                "INSERT INTO feriado (estabelecimento_id, data, nome, tipo, registrado_por)"
                        + " VALUES (?, CAST(? AS date), 'Teste', ?, 'teste') RETURNING id",
                Long.class,
                estabelecimentoId,
                data,
                tipo);
    }

    @Test
    @DisplayName("tipo fora da lista e segundo feriado ativo na mesma data são recusados")
    void restricoes() {
        JdbcTemplate banco = new JdbcTemplate(fonte);
        long est = criarEstabelecimento().getId();
        inserir(banco, est, "2031-05-10", "FERIADO");

        assertThatThrownBy(() -> inserir(banco, est, "2031-05-11", "FOLGA"))
                .hasMessageContaining("ck_feriado_tipo");
        assertThatThrownBy(() -> inserir(banco, est, "2031-05-10", "FACULTATIVO"))
                .hasMessageContaining("uk_feriado_ativo_por_data");
    }

    @Test
    @DisplayName("depois de removido, a mesma data aceita um feriado novo")
    void removidoLiberaAData() {
        JdbcTemplate banco = new JdbcTemplate(fonte);
        long est = criarEstabelecimento().getId();
        long id = inserir(banco, est, "2031-06-10", "FERIADO");
        banco.update(
                "UPDATE feriado SET removido_em = now(), removido_por = 'teste' WHERE id = ?", id);

        assertThatCode(() -> inserir(banco, est, "2031-06-10", "FERIADO"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() ->
                        banco.update(
                                "UPDATE feriado SET removido_em = now() WHERE id <> ? AND estabelecimento_id = ?",
                                id,
                                est))
                .hasMessageContaining("ck_feriado_remocao");
    }
}
