package com.saap.common.config;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// El reloj se inyecta (en vez de llamar a now() en cualquier lado) para que
// los tests puedan usar un reloj fijo.
//
// Solo para pruebas y ensayos: la propiedad saap.reloj.fijo (variable de entorno SAAP_RELOJ_FIJO) con un
// instante ISO en UTC, por ejemplo 2026-11-17T20:15:00Z (= martes 17:15 en Buenos Aires), congela
// "ahora" para todo el dominio (plan, barrido, detector, alertas). Vacía (lo normal), usa el reloj real.
@Configuration
public class RelojConfig {

    @Bean
    public Clock reloj(@Value("${saap.reloj.fijo:}") String fijo) {
        if (fijo == null || fijo.isBlank()) {
            return Clock.systemUTC();
        }
        try {
            return Clock.fixed(Instant.parse(fijo.trim()), java.time.ZoneOffset.UTC);
        } catch (DateTimeParseException ex) {
            throw new IllegalStateException("saap.reloj.fijo debe ser un instante ISO en UTC (por ejemplo 2026-11-17T20:15:00Z), no '" + fijo + "'", ex);
        }
    }
}
