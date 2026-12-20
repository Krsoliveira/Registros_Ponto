package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import com.app.registro_ponto.dominio.EspelhoMensal;
import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.servico.EspelhoServico;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

/** Os dados do espelho do mês (#231), com o banco de verdade. */
class EspelhoMensalTest extends IntegracaoBase {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String MOTIVO = "Marcou o tipo errado por engano";

    @Autowired private EspelhoServico espelho;
    @Autowired private DataSource fonte;

    private final LocalDate hoje = LocalDate.now(ZONA);

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(fonte);
    }

    private Usuario funcionarioDesde(Estabelecimento est, int diasAtras) {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO, est);
        u.getFuncionario().setPrimeiroDiaDeTrabalho(hoje.minusDays(diasAtras));
        funcionarios.save(u.getFuncionario());
        return u;
    }

    private void expediente(Usuario u, Estabelecimento est, int diasAtras) {
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", diasAtras, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", diasAtras, "17:00");
    }

    private EspelhoMensal montar(Usuario u, YearMonth mes) {
        return espelho.montar(u.getFuncionario().getMatricula(), mes);
    }

    private static EspelhoMensal.Dia dia(EspelhoMensal e, LocalDate data) {
        return e.dias().stream().filter(d -> d.data().equals(data)).findFirst().orElseThrow();
    }

    /** 12x36 desde sempre, para o esperado não ser o de segunda a sexta. */
    private void jornadaEmCiclo(Usuario u) {
        jdbc().update(
                        "INSERT INTO jornada_funcionario (funcionario_id, carga_horaria_semanal,"
                                + " vigente_desde, registrado_por, minutos_por_dia, referencia_do_ciclo,"
                                + " feriado_abate) VALUES (?, 38.5, DATE '1900-01-01', 'teste',"
                                + " '{660,0}', ?, TRUE)",
                        u.getFuncionario().getId(),
                        java.sql.Date.valueOf(hoje.minusDays(4)));
    }

    private void feriado(Estabelecimento est, LocalDate data) {
        jdbc().update(
                        "INSERT INTO feriado (estabelecimento_id, data, nome, tipo, registrado_por)"
                                + " VALUES (?, ?, 'Padroeira de teste', 'FERIADO', 'teste')",
                        est.getId(),
                        java.sql.Date.valueOf(data));
    }

    private void incluirEntrada(Usuario u, LocalDate data, String hora) {
        jdbc().update(
                        "INSERT INTO tratamento_marcacao (funcionario_id, estabelecimento_id,"
                                + " tipo_marcacao, instante_declarado, fuso_minutos, hora_declarada,"
                                + " justificativa, instante_registro, ator_usuario_id, ator_login)"
                                + " SELECT ?, ?, 'ENTRADA', (t.h + interval '3 hours') AT TIME ZONE 'UTC',"
                                + " -180, t.h, 'Esqueci de bater a entrada', now(), ?, ?"
                                + " FROM (SELECT CAST(? AS timestamp) AS h) t",
                        u.getFuncionario().getId(),
                        u.getFuncionario().getEstabelecimento().getId(),
                        u.getId(),
                        u.getLogin(),
                        data + " " + hora);
    }

    private void desconsiderar(Usuario u, String tipo) {
        jdbc().update(
                        "INSERT INTO desconsideracao_marcacao (pedido_id, funcionario_id,"
                                + " registro_ponto_id, motivo, instante_registro, ator_usuario_id,"
                                + " ator_login) SELECT gen_random_uuid(), funcionario_id, id, ?, now(),"
                                + " ?, ? FROM registros_ponto WHERE funcionario_id = ? AND"
                                + " tipo_marcacao = ?",
                        MOTIVO,
                        u.getId(),
                        u.getLogin(),
                        u.getFuncionario().getId(),
                        tipo);
    }

    @Test
    @DisplayName("CA-02: original, incluída, desconsiderada e sem par aparecem identificadas")
    void marcacoesDoDia() {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = funcionarioDesde(est, 10);
        LocalDate data = hoje.minusDays(2);
        semearMarcacaoEm(u.getFuncionario(), est, "ENTRADA", 2, "08:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_INTERVALO", 2, "10:00");
        semearMarcacaoEm(u.getFuncionario(), est, "SAIDA_FINAL", 2, "12:00");
        desconsiderar(u, "SAIDA_INTERVALO");
        incluirEntrada(u, data, "13:00");

        EspelhoMensal e = montar(u, YearMonth.from(data));
        EspelhoMensal.Dia d = dia(e, data);

        assertThat(d.marcas())
                .extracting(
                        m -> m.hora().toLocalTime().toString(),
                        EspelhoMensal.Marca::incluida,
                        EspelhoMensal.Marca::desconsiderada,
                        EspelhoMensal.Marca::motivo)
                .containsExactly(
                        tuple("08:00", false, false, null),
                        tuple("10:00", false, true, MOTIVO),
                        tuple("12:00", false, false, null),
                        tuple("13:00", true, false, null));
        // Só o par 08:00 a 12:00 soma: a desconsiderada às 10:00 não fecha o trecho.
        assertThat(d.trabalhado()).isEqualTo(4.0);
        assertThat(e.totais().trabalhado()).isEqualTo(4.0);
        assertThat(d.avisos()).anyMatch(a -> a.contains("13:00") && a.contains("sem a saída"));
        assertThat(e.identificacao().cpf()).isEqualTo(u.getFuncionario().getCpf());
        assertThat(e.identificacao().empregadorDocumento()).isEqualTo(est.getDocumento());
        assertThat(e.identificacao().toString())
                .doesNotContain(u.getFuncionario().getCpf(), u.getFuncionario().getNome());
    }

    @Test
    @DisplayName("CA-03: no mês corrente o saldo é o do banco de horas, com ciclo, feriado e folga")
    void saldoIgualAoDoBanco() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = funcionarioDesde(est, 45);
        jornadaEmCiclo(u);
        LocalDate diaDeFeriado = hoje.minusDays(2);
        feriado(est, diaDeFeriado);
        expediente(u, est, 40);
        expediente(u, est, 4);
        expediente(u, est, 1);
        String token = entrar(u);
        String compensacao =
                "{\"motivo\":\"Folga\",\"horasCompensadas\":3.0,\"tipo\":\"CHEGAR_TARDE\","
                        + "\"dataCompensacao\":\"%s\"}";
        enviar(
                token,
                "/api/banco-horas/compensacao",
                compensacao.formatted(hoje.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))));

        EspelhoMensal e = montar(u, YearMonth.from(hoje));
        var banco =
                new ObjectMapper()
                        .readTree(
                                consultar(token, "/api/banco-horas")
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString());

        assertThat(banco.get("totalCompensado").asDouble()).isEqualTo(3.0);
        assertThat(e.totais().saldoAcumulado()).isEqualTo(banco.get("saldo").asDouble());
        assertThat(e.totais().compensado()).isEqualTo(3.0);
        assertThat(e.parcial()).isTrue();
        assertThat(e.dias()).hasSize(hoje.getDayOfMonth());
        assertThat(e.identificacao().padrao()).isNotNull();
    }

    @Test
    @DisplayName("CA-04: o mês passado conta só os dias dele; antes do primeiro ponto, zero")
    void mesPassado() {
        Estabelecimento est = criarEstabelecimento();
        Usuario u = funcionarioDesde(est, 100);
        LocalDate antigo = hoje.minusDays(40);
        expediente(u, est, 40);
        expediente(u, est, 1);
        YearMonth mes = YearMonth.from(antigo);

        EspelhoMensal e = montar(u, mes);
        EspelhoMensal anterior = montar(u, mes.minusMonths(1));

        assertThat(e.parcial()).isFalse();
        assertThat(e.dias()).hasSize(mes.lengthOfMonth());
        assertThat(e.totais().trabalhado()).isEqualTo(9.0);
        assertThat(e.totais().esperado())
                .isEqualTo(
                        e.dias().stream().mapToDouble(EspelhoMensal.Dia::esperado).sum(),
                        within(0.01));
        // O primeiro ponto é neste mês: antes dele não se espera nada, mesmo já contratado.
        assertThat(e.dias())
                .filteredOn(d -> d.data().isBefore(antigo))
                .allMatch(d -> d.esperado() == 0);
        assertThat(e.totais().saldoAcumulado()).isEqualTo(e.totais().diferenca(), within(0.01));
        assertThat(anterior.totais()).isEqualTo(new EspelhoMensal.Totais(0, 0, 0, 0, 0));
        assertThat(anterior.dias()).allMatch(d -> d.esperado() == 0 && d.marcas().isEmpty());
    }

    @Test
    @DisplayName("CA-05: mês futuro e matrícula inexistente são recusados")
    void recusas() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        YearMonth proximo = YearMonth.from(hoje).plusMonths(1);

        assertThatThrownBy(() -> montar(u, proximo))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("O mês ainda não começou.");
        assertThatThrownBy(() -> espelho.montar("NAO-EXISTE", YearMonth.from(hoje)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Funcionário não encontrado.");
    }
}
