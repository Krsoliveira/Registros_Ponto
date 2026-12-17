package com.app.registro_ponto.config;

import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Confere, na subida, que o papel do banco usado pela aplicação não consegue alterar nem apagar as
 * tabelas imutáveis (marcações e trilha de eventos). Cobre o erro que a permissão sozinha não
 * avisa: alguém configurar a aplicação com o dono do banco, ou conceder {@code UPDATE} por engano.
 * Roda depois das migrações (Flyway é um singleton) e antes de o servidor aceitar requisições.
 */
@Component
public class PapelDoBancoGuarda implements SmartInitializingSingleton {

    private static final Logger LOG = LoggerFactory.getLogger(PapelDoBancoGuarda.class);

    /**
     * Tabelas de só inserção. Tabela imutável nova entra aqui, na migração e no teste da guarda.
     */
    static final List<String> TABELAS_IMUTAVEIS =
            List.of(
                    "registros_ponto",
                    "evento_arp",
                    "tratamento_marcacao",
                    "desconsideracao_marcacao");

    private static final String CONSULTA =
            "SELECT r.rolname, r.rolsuper,"
                    + " has_table_privilege(r.rolname, ?, 'UPDATE'),"
                    + " has_table_privilege(r.rolname, ?, 'DELETE'),"
                    + " has_table_privilege(r.rolname, ?, 'TRUNCATE')"
                    + " FROM pg_roles r WHERE r.rolname = current_user";

    private final JdbcTemplate jdbc;
    private final boolean exigirPapelRestrito;

    public PapelDoBancoGuarda(
            DataSource dataSource,
            @Value("${app.banco.exigir-papel-restrito:true}") boolean exigirPapelRestrito) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.exigirPapelRestrito = exigirPapelRestrito;
    }

    @Override
    public void afterSingletonsInstantiated() {
        verificar();
    }

    /**
     * Recusa (ou só avisa, conforme a configuração) se o papel puder alterar registros imutáveis.
     */
    public void verificar() {
        String papel = null;
        List<String> excessos = new ArrayList<>();
        for (String tabela : TABELAS_IMUTAVEIS) {
            PermissoesDoPapel permissoes =
                    jdbc.queryForObject(
                            CONSULTA,
                            (rs, i) ->
                                    new PermissoesDoPapel(
                                            rs.getString(1),
                                            rs.getBoolean(2),
                                            rs.getBoolean(3),
                                            rs.getBoolean(4),
                                            rs.getBoolean(5)),
                            tabela,
                            tabela,
                            tabela);
            papel = permissoes.papel();
            for (String excesso : permissoes.excessos()) {
                String descricao =
                        excesso.equals("superusuário") ? excesso : excesso + " em " + tabela;
                if (!excessos.contains(descricao)) {
                    excessos.add(descricao);
                }
            }
        }
        if (excessos.isEmpty()) {
            return;
        }
        String mensagem =
                "O papel de banco '"
                        + papel
                        + "' da aplicação não pode alterar registros imutáveis, mas tem: "
                        + String.join(", ", excessos)
                        + ". Conecte a aplicação com o papel restrito (DB_USER) e deixe o dono só"
                        + " para o Flyway (DB_OWNER_USER). Ver docs/operacao/papeis-do-banco.md.";
        if (exigirPapelRestrito) {
            throw new IllegalStateException(mensagem);
        }
        LOG.warn(mensagem);
    }

    record PermissoesDoPapel(
            String papel, boolean superusuario, boolean update, boolean delete, boolean truncate) {

        List<String> excessos() {
            List<String> excessos = new ArrayList<>();
            if (superusuario) {
                excessos.add("superusuário");
            }
            if (update) {
                excessos.add("UPDATE");
            }
            if (delete) {
                excessos.add("DELETE");
            }
            if (truncate) {
                excessos.add("TRUNCATE");
            }
            return excessos;
        }
    }
}
