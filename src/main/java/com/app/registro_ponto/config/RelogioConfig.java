package com.app.registro_ponto.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Relógio único da aplicação, na zona de negócio. O "agora" do código (hora local da marcação,
 * "hoje" do banco de horas e do painel) vem daqui, e não da zona do servidor: um servidor em UTC
 * gravaria a hora local errada. Zona inválida derruba a subida.
 */
@Configuration
public class RelogioConfig {

    @Bean
    public Clock relogio(@Value("${app.fuso:America/Sao_Paulo}") String fuso) {
        return Clock.system(ZoneId.of(fuso));
    }
}
