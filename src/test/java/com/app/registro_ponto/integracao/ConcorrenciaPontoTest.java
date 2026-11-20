package com.app.registro_ponto.integracao;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.registro_ponto.modelo.Usuario;
import com.app.registro_ponto.modelo.Usuario.Perfil;
import com.app.registro_ponto.repositorio.RegistroPontoRepositorio;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Duas requisições chegando juntas, o caso que repositório em memória nunca mostra. */
class ConcorrenciaPontoTest extends IntegracaoBase {

    private static final int RODADAS = 10;

    @Autowired private RegistroPontoRepositorio registros;

    @Test
    @DisplayName("duas entradas simultâneas do mesmo funcionário gravam uma só")
    void entradaEmDobro() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int rodada = 1; rodada <= RODADAS; rodada++) {
                Usuario u = criarUsuario(Perfil.FUNCIONARIO);
                String token = entrar(u);
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Integer>> respostas = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    respostas.add(
                            pool.submit(
                                    () -> {
                                        largada.await();
                                        return baterPonto(token, "ENTRADA")
                                                .andReturn()
                                                .getResponse()
                                                .getStatus();
                                    }));
                }
                largada.countDown();
                long aceitas = 0;
                for (Future<Integer> r : respostas) {
                    if (r.get() == 200) {
                        aceitas++;
                    }
                }

                int gravadas =
                        registros
                                .findByFuncionarioIdOrderByHoraMarcacaoDesc(u.getFuncionario().getId())
                                .size();
                assertThat(gravadas).as("entradas gravadas na rodada %d", rodada).isEqualTo(1);
                assertThat(aceitas).as("respostas 200 na rodada %d", rodada).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
