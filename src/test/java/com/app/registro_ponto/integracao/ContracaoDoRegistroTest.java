package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** V5 (T4c): o banco recusa marcação incompleta, com NSR repetido ou com hora local incoerente. */
class ContracaoDoRegistroTest extends IntegracaoBase {

    private static final AtomicLong PROXIMO_NSR = new AtomicLong(1_000);
    private static final String HASH = "a".repeat(64);
    private static final String INSERIR =
            "INSERT INTO registros_ponto (funcionario_id, hora_marcacao, tipo_marcacao, nsr,"
                    + " estabelecimento_id, cpf, instante_marcacao, instante_gravacao, fuso_minutos,"
                    + " hash, hash_anterior, versao_hash, origem) VALUES (?,"
                    + " CAST(? AS TIMESTAMP), 'ENTRADA', ?, ?, ?, CAST(? AS TIMESTAMPTZ),"
                    + " CAST(? AS TIMESTAMPTZ), ?, ?, ?, 1, ?)";
    private static final String HORA_LOCAL = "2026-01-05 08:00:00";
    private static final String INSTANTE_UTC = "2026-01-05T11:00:00Z";

    @Autowired private DataSource dataSource;

    @Test
    @DisplayName("marcação completa e coerente é aceita")
    void completaEAceita() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        assertThat(inserir(u, proximoNsr(), HORA_LOCAL, -180, u.getFuncionario().getCpf(), "NOVA"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("sem NSR, o banco recusa")
    void semNsr() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        assertThatThrownBy(() -> inserir(u, null, HORA_LOCAL, -180, "52998224725", "NOVA"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("NSR repetido no mesmo estabelecimento, o banco recusa")
    void nsrRepetido() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);
        long nsr = proximoNsr();
        inserir(u, nsr, HORA_LOCAL, -180, "52998224725", "NOVA");

        assertThatThrownBy(() -> inserir(u, nsr, HORA_LOCAL, -180, "52998224725", "NOVA"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("hora local que não bate com o instante UTC mais o fuso, o banco recusa")
    void horaLocalIncoerente() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        assertThatThrownBy(() ->
                        inserir(
                                u,
                                proximoNsr(),
                                "2026-01-05 09:00:00",
                                -180,
                                "52998224725",
                                "NOVA"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("sem CPF só é aceito na marcação migrada")
    void semCpfSoNaMigrada() {
        Usuario u = criarUsuario(Perfil.FUNCIONARIO);

        assertThatThrownBy(() -> inserir(u, proximoNsr(), HORA_LOCAL, -180, null, "NOVA"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(inserir(u, proximoNsr(), HORA_LOCAL, -180, null, "MIGRADA")).isEqualTo(1);
    }

    private int inserir(
            Usuario u, Long nsr, String horaLocal, int fuso, String cpf, String origem) {
        return new JdbcTemplate(dataSource)
                .update(
                        INSERIR,
                        u.getFuncionario().getId(),
                        horaLocal,
                        nsr,
                        u.getFuncionario().getEstabelecimento().getId(),
                        cpf,
                        INSTANTE_UTC,
                        INSTANTE_UTC,
                        fuso,
                        HASH,
                        "0".repeat(64),
                        origem);
    }

    private static long proximoNsr() {
        return PROXIMO_NSR.incrementAndGet();
    }
}
