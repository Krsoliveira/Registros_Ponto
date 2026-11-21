package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** CA-06 (camada do gatilho): o banco recusa alterar ou apagar marcação, mesmo para o dono. */
class ImutabilidadeNoBancoTest extends IntegracaoBase {

    private static final String RECUSA = "imutavel";

    @Autowired private DataSource dataSource;

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }

    private Estabelecimento comUmaMarcacao() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        int status = baterPonto(entrar(u), "ENTRADA").andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(200);
        return est;
    }

    private long marcacoesDe(Estabelecimento est) {
        return jdbc().queryForObject(
                        "SELECT COUNT(*) FROM registros_ponto WHERE estabelecimento_id = ?",
                        Long.class,
                        est.getId());
    }

    @Test
    @DisplayName("UPDATE em marcação é recusado pelo banco e a linha não muda")
    void updateRecusado() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() ->
                        jdbc().update(
                                        "UPDATE registros_ponto SET tipo_marcacao = 'SAIDA_FINAL' WHERE estabelecimento_id = ?",
                                        est.getId()))
                .hasMessageContaining(RECUSA);

        assertThat(
                        jdbc().queryForObject(
                                        "SELECT tipo_marcacao FROM registros_ponto WHERE estabelecimento_id = ?",
                                        String.class,
                                        est.getId()))
                .isEqualTo("ENTRADA");
    }

    @Test
    @DisplayName("DELETE em marcação é recusado pelo banco e a linha continua lá")
    void deleteRecusado() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() ->
                        jdbc().update(
                                        "DELETE FROM registros_ponto WHERE estabelecimento_id = ?",
                                        est.getId()))
                .hasMessageContaining(RECUSA);

        assertThat(marcacoesDe(est)).isEqualTo(1);
    }

    @Test
    @DisplayName("TRUNCATE na tabela de marcações é recusado")
    void truncateRecusado() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThatThrownBy(() -> jdbc().execute("TRUNCATE TABLE registros_ponto CASCADE"))
                .hasMessageContaining(RECUSA);

        assertThat(marcacoesDe(est)).isEqualTo(1);
    }

    @Test
    @DisplayName("inserir marcação continua funcionando, e as outras tabelas seguem graváveis")
    void insercaoEOutrasTabelasContinuamLivres() throws Exception {
        Estabelecimento est = comUmaMarcacao();

        assertThat(
                        jdbc().update(
                                        "UPDATE estabelecimentos SET endereco = 'Rua Nova, 1' WHERE id = ?",
                                        est.getId()))
                .isEqualTo(1);
        assertThat(marcacoesDe(est)).isEqualTo(1);
    }
}
