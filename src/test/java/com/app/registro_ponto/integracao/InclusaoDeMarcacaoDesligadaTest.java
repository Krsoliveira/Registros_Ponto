package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.time.LocalDate;
import java.time.ZoneId;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A inclusão vem desligada: sem a chave, ninguém inclui nada. E, ligada, sem trilha não há inclusão
 * (fail-closed). Aqui a chave está no padrão (desligada) e o teste de trilha liga só a si mesmo.
 */
class InclusaoDeMarcacaoDesligadaTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String PEDIDO =
            "{\"marcacoes\":[{\"tipoMarcacao\":\"SAIDA_FINAL\",\"dataHora\":\"%s\"}],"
                    + "\"justificativa\":\"Esqueci de bater a saída ontem\"}";

    @Autowired private DataSource fonte;

    private static String ontemAs17() {
        return LocalDate.now(ZONA).minusDays(1).atTime(17, 0).toString();
    }

    private Usuario comEntradaDeOntem(Estabelecimento est) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 1, "08:00");
        return u;
    }

    private long inclusoesDe(Usuario u) {
        return new JdbcTemplate(fonte)
                .queryForObject(
                        "SELECT count(*) FROM tratamento_marcacao WHERE funcionario_id = ?",
                        Long.class,
                        u.getFuncionario().getId());
    }

    @Test
    @DisplayName("com a chave desligada (padrão) a inclusão é recusada com 403 e nada é gravado")
    void chaveDesligadaRecusa() throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        String token = entrar(u);

        int status =
                enviar(token, "/api/ponto/inclusoes", PEDIDO.formatted(ontemAs17()))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        String tipos =
                consultar(token, "/api/ponto/tipos-disponiveis")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(status).isEqualTo(403);
        assertThat(inclusoesDe(u)).isZero();
        assertThat(tipos).contains("\"inclusaoDeMarcacaoHabilitada\":false");
    }

    @Test
    @DisplayName("com a chave desligada a declaração de período também é recusada com 403")
    void chaveDesligadaRecusaOPeriodo() throws Exception {
        Usuario u = comEntradaDeOntem(criarEstabelecimento());
        LocalDate ontem = LocalDate.now(ZONA).minusDays(1);
        String pedido =
                "{\"escalaId\":1,\"inicio\":\"%s\",\"fim\":\"%s\",\"justificativa\":\"Esqueci de marcar o dia inteiro\"}"
                        .formatted(ontem, ontem);

        int status =
                enviar(entrar(u), "/api/ponto/inclusoes/periodo", pedido)
                        .andReturn()
                        .getResponse()
                        .getStatus();

        assertThat(status).isEqualTo(403);
        assertThat(inclusoesDe(u)).isZero();
    }
}
