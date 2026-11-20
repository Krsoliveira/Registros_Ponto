package com.app.registro_ponto;

import com.app.registro_ponto.integracao.PostgresTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(PostgresTestConfig.class)
class RegistroPontoApplicationTests {

    @Test
    void contextLoads() {}
}
