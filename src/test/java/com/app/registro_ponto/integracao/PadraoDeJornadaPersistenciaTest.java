package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.dominio.PadraoDeJornada;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.JornadaFuncionario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.JornadaFuncionarioRepositorio;
import com.app.registro_ponto.servico.JornadaServico;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** O padrão em ciclo gravado na V22, lido pela aplicação e barrado pelo banco (#149). */
class PadraoDeJornadaPersistenciaTest extends IntegracaoBase {

    private static final LocalDate SEGUNDA = LocalDate.of(2030, 11, 4);

    @Autowired private JornadaFuncionarioRepositorio jornadas;
    @Autowired private JornadaServico jornadaServico;
    @Autowired private DataSource fonte;

    @Test
    @DisplayName("o padrão gravado volta igual e muda o esperado e os dias de trabalho")
    void gravaECalcula() {
        Funcionario f = criarUsuario(Perfil.FUNCIONARIO).getFuncionario();
        PadraoDeJornada padrao =
                new PadraoDeJornada(List.of(480, 480, 480, 480, 480, 240, 0), SEGUNDA, true);
        JornadaFuncionario vigencia =
                new JornadaFuncionario(
                        f.getId(), BigDecimal.valueOf(44), SEGUNDA, Instant.now(), "teste");
        vigencia.definirPadrao(padrao);

        Long id = jornadas.saveAndFlush(vigencia).getId();

        assertThat(jornadas.findById(id).orElseThrow().getPadrao()).isEqualTo(padrao);
        assertThat(jornadaServico.horasEsperadas(f, SEGUNDA, SEGUNDA.plusDays(6))).isEqualTo(44.0);
        Predicate<LocalDate> dias = jornadaServico.diasDeTrabalho(f, SEGUNDA, SEGUNDA.plusDays(6));
        assertThat(dias.test(SEGUNDA.plusDays(5))).isTrue();
        assertThat(dias.test(SEGUNDA.plusDays(6))).isFalse();
    }

    @Test
    @DisplayName("CA-06: o banco recusa ciclo inválido e padrão pela metade")
    void bancoRecusa() {
        Long funcionario = criarUsuario(Perfil.FUNCIONARIO).getFuncionario().getId();

        for (String ciclo :
                List.of(
                        "'{480}'",
                        "array_fill(480, ARRAY[29])",
                        "'{480,-1}'",
                        "'{480,1441}'",
                        "'{0,0}'",
                        "'{480,NULL}'",
                        "'{{480,0},{480,0}}'")) {
            assertThatThrownBy(() -> inserir(funcionario, ciclo, "DATE '2030-01-07'", "TRUE"))
                    .as(ciclo)
                    .hasMessageContaining("ck_jornada_funcionario_ciclo");
        }
        assertThatThrownBy(() -> inserir(funcionario, "'{480,0}'", "NULL", "TRUE"))
                .hasMessageContaining("ck_jornada_funcionario_padrao_completo");
        assertThatThrownBy(() -> inserir(funcionario, "'{480,0}'", "DATE '2030-01-07'", "NULL"))
                .hasMessageContaining("ck_jornada_funcionario_padrao_completo");
    }

    private void inserir(Long funcionario, String ciclo, String referencia, String abate) {
        new JdbcTemplate(fonte)
                .update(
                        "INSERT INTO jornada_funcionario (funcionario_id, carga_horaria_semanal,"
                                + " vigente_desde, registrado_por, minutos_por_dia,"
                                + " referencia_do_ciclo, feriado_abate) VALUES (?, 44,"
                                + " DATE '2040-01-01', 'teste', CAST("
                                + ciclo
                                + " AS smallint[]), "
                                + referencia
                                + ", "
                                + abate
                                + ")",
                        funcionario);
    }
}
