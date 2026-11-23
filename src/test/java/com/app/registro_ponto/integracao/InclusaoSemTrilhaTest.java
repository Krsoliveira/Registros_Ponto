package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.TipoEvento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.TrilhaServico;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Sem trilha não há inclusão: se o registro do evento falha, a inclusão inteira é desfeita. */
@TestPropertySource(properties = "app.tratamento.inclusao-pelo-funcionario=true")
class InclusaoSemTrilhaTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");

    @Autowired private DataSource fonte;
    @MockitoBean private TrilhaServico trilha;

    @Test
    @DisplayName("se a trilha falha, a inclusão não fica gravada (fail-closed)")
    void trilhaFalhaDesfazATudo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        doThrow(new IllegalStateException("trilha indisponível"))
                .when(trilha)
                .registrar(eq(TipoEvento.INCLUSAO_DE_MARCACAO), any(), any(), any());
        String ontem = LocalDate.now(ZONA).minusDays(1).atTime(17, 0).toString();
        String pedido =
                ("{\"marcacoes\":[{\"tipoMarcacao\":\"SAIDA_FINAL\",\"dataHora\":\"%s\"}],"
                                + "\"justificativa\":\"Esqueci de bater a saída ontem\"}")
                        .formatted(ontem);

        int status =
                enviar(entrar(u), "/api/ponto/inclusoes", pedido)
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(500);
        assertThat(
                        new JdbcTemplate(fonte)
                                .queryForObject(
                                        "SELECT count(*) FROM tratamento_marcacao WHERE funcionario_id = ?",
                                        Long.class,
                                        u.getFuncionario().getId()))
                .isZero();
    }
}
