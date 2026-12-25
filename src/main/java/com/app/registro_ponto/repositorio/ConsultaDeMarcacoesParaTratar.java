package com.app.registro_ponto.repositorio;

import com.app.registro_ponto.dto.MarcacaoParaTratarDTO;
import com.app.registro_ponto.modelo.RegistroPonto.TipoMarcacao;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Consulta conjunta de originais e inclusões, incluindo as marcações desconsideradas. */
@Repository
public class ConsultaDeMarcacoesParaTratar {
    private static final String MARCACOES =
            """
            SELECT r.id, 'REGISTRO' AS origem, r.tipo_marcacao, r.hora_marcacao AS hora,
                   d.motivo
            FROM registros_ponto r
            LEFT JOIN desconsideracao_marcacao d ON d.registro_ponto_id = r.id
            WHERE r.funcionario_id = :funcionario AND r.hora_marcacao BETWEEN :inicio AND :fim
            UNION ALL
            SELECT t.id, 'INCLUSAO' AS origem, t.tipo_marcacao, t.hora_declarada AS hora,
                   d.motivo
            FROM tratamento_marcacao t
            LEFT JOIN desconsideracao_marcacao d ON d.tratamento_id = t.id
            WHERE t.funcionario_id = :funcionario AND t.hora_declarada BETWEEN :inicio AND :fim
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ConsultaDeMarcacoesParaTratar(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page<MarcacaoParaTratarDTO> pagina(
            Long funcionario, LocalDateTime inicio, LocalDateTime fim, Pageable pagina) {
        var parametros =
                new MapSqlParameterSource()
                        .addValue("funcionario", funcionario)
                        .addValue("inicio", inicio)
                        .addValue("fim", fim)
                        .addValue("limite", pagina.getPageSize())
                        .addValue("deslocamento", pagina.getOffset());
        Long total =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM (" + MARCACOES + ") dados", parametros, Long.class);
        List<MarcacaoParaTratarDTO> itens =
                jdbc.query(
                        "SELECT * FROM ("
                                + MARCACOES
                                + ") dados "
                                + "ORDER BY hora DESC, origem ASC, id DESC LIMIT :limite OFFSET :deslocamento",
                        parametros,
                        (rs, linha) -> {
                            TipoMarcacao tipo = TipoMarcacao.valueOf(rs.getString("tipo_marcacao"));
                            String motivo = rs.getString("motivo");
                            return new MarcacaoParaTratarDTO(
                                    rs.getLong("id"),
                                    rs.getString("origem"),
                                    tipo.name(),
                                    tipo.getLabel(),
                                    rs.getObject("hora", LocalDateTime.class)
                                            .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                                    motivo != null,
                                    motivo);
                        });
        return new PageImpl<>(itens, pagina, total == null ? 0 : total);
    }
}
