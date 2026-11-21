package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Estabelecimento;
import com.app.registro_ponto.modelo.Funcionario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * #18: sem consulta dentro de loop. Mede quantos comandos SQL uma listagem gasta com poucos e com
 * muitos funcionários: o número não pode crescer com o tamanho da equipe (N+1).
 */
class ConsultasDasListagensTest extends IntegracaoBase {

    private static final int EQUIPE_ACRESCENTADA = 20;

    /** Folga para variações pequenas (ex.: uma consulta a mais em cache frio). */
    private static final int FOLGA = 2;

    @Autowired private EntityManagerFactory fabrica;

    private long comandosDe(String token, String caminho) throws Exception {
        Statistics estatisticas = fabrica.unwrap(SessionFactory.class).getStatistics();
        estatisticas.clear();
        int status = consultar(token, caminho).andReturn().getResponse().getStatus();
        assertThat(status).as("GET %s", caminho).isEqualTo(200);
        return estatisticas.getPrepareStatementCount();
    }

    /**
     * Duas marcações de hoje para o funcionário, direto no banco (rápido e sem depender do
     * relógio).
     */
    /** Duas marcações de hoje para o funcionário. */
    private void semearMarcacoes(Funcionario f, Estabelecimento est) {
        semearMarcacao(f, est, "ENTRADA");
        semearMarcacao(f, est, "SAIDA_FINAL");
    }

    private void acrescentarEquipe(Estabelecimento est, int quantos) {
        for (int i = 0; i < quantos; i++) {
            semearMarcacoes(criarUsuario(Perfil.FUNCIONARIO, est).getFuncionario(), est);
        }
    }

    private void exigirSemCrescimento(String rotulo, long antes, long depois) {
        System.out.printf(
                "MEDIDA %s: %d comandos com a equipe pequena, %d com +%d funcionários%n",
                rotulo, antes, depois, EQUIPE_ACRESCENTADA);
        assertThat(depois)
                .as("%s: comandos SQL não podem crescer com a equipe (N+1)", rotulo)
                .isLessThanOrEqualTo(antes + FOLGA);
    }

    @Test
    @DisplayName("listar funcionários gasta o mesmo número de comandos com 3 ou com 23 pessoas")
    void listaDeFuncionariosSemNMaisUm() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        acrescentarEquipe(est, 3);
        String rh = entrar(criarUsuario(Perfil.RH, est));
        long antes = comandosDe(rh, "/api/funcionarios");

        acrescentarEquipe(est, EQUIPE_ACRESCENTADA);
        long depois = comandosDe(rh, "/api/funcionarios");

        exigirSemCrescimento("GET /api/funcionarios", antes, depois);
    }

    @Test
    @DisplayName("o painel do admin gasta o mesmo número de comandos com 3 ou com 23 pessoas")
    void painelDoAdminSemNMaisUm() throws Exception {
        Estabelecimento est = criarEstabelecimento();
        acrescentarEquipe(est, 3);
        String admin = entrar(criarUsuario(Perfil.ADMIN, est));
        long antes = comandosDe(admin, "/api/dashboard/admin");

        acrescentarEquipe(est, EQUIPE_ACRESCENTADA);
        long depois = comandosDe(admin, "/api/dashboard/admin");

        exigirSemCrescimento("GET /api/dashboard/admin", antes, depois);
    }
}
