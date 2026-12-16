package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.TrilhaServico;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Sem trilha não há escala: se o registro do evento falha, a gravação inteira é desfeita. */
class EscalaSemTrilhaTest extends IntegracaoBase {

    private static final String NOME = "Sem trilha";

    @Autowired private DataSource fonte;
    @MockitoBean private TrilhaServico trilha;

    @Test
    @DisplayName("se a trilha falha, a escala não fica gravada (fail-closed)")
    void trilhaFalhaDesfazAEscala() throws Exception {
        doThrow(new IllegalStateException("trilha indisponível"))
                .when(trilha)
                .registrar(any(), any(), any(), any());
        Estabelecimento est = criarEstabelecimento();
        String token = entrar(criarUsuario(Perfil.ADMIN, est));

        int status =
                enviar(
                                token,
                                "/api/escalas",
                                TrilhaDasEscalasTest.corpo(
                                        est.getId(), NOME, "08:00", "12:00", "13:00", "17:00"))
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(500);
        assertThat(
                        new JdbcTemplate(fonte)
                                .queryForObject(
                                        "SELECT count(*) FROM escala WHERE nome = ?",
                                        Long.class,
                                        NOME))
                .isZero();
    }

    @Test
    @DisplayName("se a trilha falha ao alterar ou desativar, a escala segue como estava")
    void trilhaFalhaNaoMudaAEscalaExistente() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        String token = entrar(criarUsuario(Perfil.ADMIN, est));
        String nome = "Existente sem trilha";
        long id =
                new ObjectMapper()
                        .readTree(
                                enviar(
                                                token,
                                                "/api/escalas",
                                                TrilhaDasEscalasTest.corpo(
                                                        est.getId(),
                                                        nome,
                                                        "08:00",
                                                        "12:00",
                                                        "13:00",
                                                        "17:00"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id")
                        .asLong();
        doThrow(new IllegalStateException("trilha indisponível"))
                .when(trilha)
                .registrar(any(), any(), any(), any());

        int alterar =
                substituir(
                                token,
                                "/api/escalas/" + id,
                                TrilhaDasEscalasTest.corpo(
                                        est.getId(),
                                        "Outro nome",
                                        "07:00",
                                        "11:00",
                                        "12:00",
                                        "16:00"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        int desativar =
                alterar(token, "/api/escalas/" + id + "/desativar")
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(alterar).isEqualTo(500);
        assertThat(desativar).isEqualTo(500);
        Map<String, Object> linha =
                new JdbcTemplate(fonte)
                        .queryForMap(
                                "SELECT nome, entrada, saida_final, ativa FROM escala WHERE id = ?",
                                id);
        assertThat(linha.get("nome")).isEqualTo(nome);
        assertThat(linha.get("entrada").toString()).isEqualTo("08:00:00");
        assertThat(linha.get("saida_final").toString()).isEqualTo("17:00:00");
        assertThat(linha.get("ativa")).isEqualTo(true);
    }
}
