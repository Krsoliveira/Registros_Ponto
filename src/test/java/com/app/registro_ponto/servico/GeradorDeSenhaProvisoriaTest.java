package com.app.registro_ponto.servico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.app.registro_ponto.dominio.PoliticaDeSenha;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GeradorDeSenhaProvisoriaTest {

    private final GeradorDeSenhaProvisoria gerador = new GeradorDeSenhaProvisoria();

    @Test
    @DisplayName("gera 12 caracteres só do alfabeto sem caracteres ambíguos")
    void formato() {
        for (int i = 0; i < 500; i++) {
            String senha = gerador.gerar();
            assertThat(senha).hasSize(GeradorDeSenhaProvisoria.TAMANHO);
            assertThat(senha).matches("[A-HJ-NP-Za-km-z2-9]{12}");
        }
    }

    @Test
    @DisplayName("não repete (dez mil senhas, nenhuma igual)")
    void naoRepete() {
        Set<String> vistas = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            vistas.add(gerador.gerar());
        }
        assertThat(vistas).hasSize(10_000);
    }

    @Test
    @DisplayName("sempre passa na política de senha")
    void passaNaPolitica() {
        for (int i = 0; i < 500; i++) {
            String senha = gerador.gerar();
            assertThatCode(() -> PoliticaDeSenha.validar(senha, "M100", "M100"))
                    .doesNotThrowAnyException();
        }
    }
}
