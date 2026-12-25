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

/** Sem trilha não há tratamento: se o registro do evento falha, nada fica gravado. */
@TestPropertySource(properties = "app.tratamento.desconsideracao-pelo-rh=true")
class TratamentoSemTrilhaTest extends IntegracaoBase {

    @Autowired private DataSource fonte;
    @MockitoBean private TrilhaServico trilha;

    @Test
    @DisplayName("se a trilha falha, a desconsideração não fica gravada (fail-closed)")
    void trilhaFalhaDesfazATudo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 1, "08:00");
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ?",
                        Long.class,
                        alvo.getFuncionario().getId());
        doThrow(new IllegalStateException("trilha indisponível"))
                .when(trilha)
                .registrar(eq(TipoEvento.MARCACAO_DESCONSIDERADA), any(), any(), any());
        String corpo =
                ("{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],"
                                + "\"motivo\":\"Marcou o tipo errado\"}")
                        .formatted(alvo.getFuncionario().getMatricula(), id);

        int status =
                enviar(entrar(criarUsuario(Perfil.RH)), "/api/ponto/tratamentos", corpo)
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(500);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT count(*) FROM desconsideracao_marcacao WHERE funcionario_id = ?",
                                Long.class,
                                alvo.getFuncionario().getId()))
                .isZero();
    }

    @Test
    @DisplayName("se a trilha da inclusão falha, a desconsideração já gravada também some")
    void trilhaDaInclusaoFalhaDesfazATudo() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario alvo = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(alvo.getFuncionario(), est, "ENTRADA", 1, "07:10");
        semearMarcacaoEm(alvo.getFuncionario(), est, "SAIDA_FINAL", 1, "17:00");
        JdbcTemplate jdbc = new JdbcTemplate(fonte);
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM registros_ponto WHERE funcionario_id = ? AND tipo_marcacao"
                                + " = 'ENTRADA'",
                        Long.class,
                        alvo.getFuncionario().getId());
        doThrow(new IllegalStateException("trilha indisponível"))
                .when(trilha)
                .registrar(eq(TipoEvento.INCLUSAO_DE_MARCACAO), any(), any(), any());
        String corpo =
                ("{\"matricula\":\"%s\",\"desconsiderar\":[{\"origem\":\"REGISTRO\",\"id\":%d}],"
                                + "\"incluir\":[{\"tipoMarcacao\":\"ENTRADA\",\"dataHora\":\"%sT08:00\"}],"
                                + "\"motivo\":\"Marcou o horário errado\"}")
                        .formatted(
                                alvo.getFuncionario().getMatricula(),
                                id,
                                LocalDate.now(ZoneId.of("America/Sao_Paulo")).minusDays(1));

        int status =
                enviar(entrar(criarUsuario(Perfil.RH)), "/api/ponto/tratamentos", corpo)
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(500);
        for (String tabela : new String[] {"desconsideracao_marcacao", "tratamento_marcacao"}) {
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT count(*) FROM " + tabela + " WHERE funcionario_id = ?",
                                    Long.class,
                                    alvo.getFuncionario().getId()))
                    .as(tabela)
                    .isZero();
        }
    }
}
