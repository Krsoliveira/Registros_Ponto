package com.app.registro_ponto.integracao;

import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Acesso ao banco de teste com o papel dono (o que roda o Flyway). A aplicação, nos testes, usa o
 * papel restrito; quem precisa simular um atacante com acesso de dono usa esta conexão.
 */
public record ConexaoDoDono(String url, String usuario, String senha) {

    public DataSource dataSource() {
        return new DriverManagerDataSource(url, usuario, senha);
    }

    public JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource());
    }
}
