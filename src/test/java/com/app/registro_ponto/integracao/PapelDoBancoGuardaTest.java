package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.config.PapelDoBancoGuarda;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** A aplicação só sobe com um papel que não consegue alterar marcações. */
class PapelDoBancoGuardaTest extends IntegracaoBase {

    @Autowired private PapelDoBancoGuarda guarda;
    @Autowired private ConexaoDoDono dono;

    @Test
    @DisplayName("o papel restrito da aplicação passa na guarda")
    void papelRestritoPassa() {
        assertThatCode(guarda::verificar).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("o dono do banco (superusuário) é recusado, sem vazar senha na mensagem")
    void donoERecusado() {
        PapelDoBancoGuarda comODono = new PapelDoBancoGuarda(dono.dataSource(), true);

        assertThatThrownBy(comODono::verificar)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("superusuário")
                .hasMessageContaining("UPDATE");
    }

    @Test
    @DisplayName(
            "UPDATE concedido por engano na trilha de eventos também é recusado, dizendo a tabela")
    void updateNaTrilha() {
        JdbcTemplate comoDono = dono.jdbc();
        comoDono.execute("GRANT UPDATE ON evento_arp TO registro_ponto_app");
        try {
            assertThatThrownBy(guarda::verificar)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("UPDATE em evento_arp")
                    .hasMessageNotContaining("registros_ponto");
        } finally {
            comoDono.execute("REVOKE UPDATE ON evento_arp FROM registro_ponto_app");
        }
        assertThatCode(guarda::verificar).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("UPDATE concedido por engano nos tratamentos de marcação também é recusado")
    void updateNosTratamentos() {
        JdbcTemplate comoDono = dono.jdbc();
        comoDono.execute("GRANT UPDATE ON tratamento_marcacao TO registro_ponto_app");
        try {
            assertThatThrownBy(guarda::verificar)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("UPDATE em tratamento_marcacao");
        } finally {
            comoDono.execute("REVOKE UPDATE ON tratamento_marcacao FROM registro_ponto_app");
        }
        assertThatCode(guarda::verificar).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("UPDATE concedido por engano nas desconsiderações de marcação também é recusado")
    void updateNasDesconsideracoes() {
        JdbcTemplate comoDono = dono.jdbc();
        comoDono.execute("GRANT UPDATE ON desconsideracao_marcacao TO registro_ponto_app");
        try {
            assertThatThrownBy(guarda::verificar)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("UPDATE em desconsideracao_marcacao");
        } finally {
            comoDono.execute("REVOKE UPDATE ON desconsideracao_marcacao FROM registro_ponto_app");
        }
        assertThatCode(guarda::verificar).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("fora da exigência (dev) só avisa e não impede a subida")
    void semExigenciaSoAvisa() {
        PapelDoBancoGuarda comODono = new PapelDoBancoGuarda(dono.dataSource(), false);

        assertThatCode(comODono::verificar).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("um papel comum com UPDATE concedido por engano também é recusado")
    void updateConcedidoPorEngano() {
        JdbcTemplate comoDono = dono.jdbc();
        comoDono.execute("GRANT UPDATE ON registros_ponto TO registro_ponto_app");
        try {
            assertThatThrownBy(guarda::verificar)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("UPDATE")
                    .hasMessageNotContaining("superusuário");
        } finally {
            comoDono.execute("REVOKE UPDATE ON registros_ponto FROM registro_ponto_app");
        }
        assertThat(guarda).isNotNull();
        assertThatCode(guarda::verificar).doesNotThrowAnyException();
    }
}
