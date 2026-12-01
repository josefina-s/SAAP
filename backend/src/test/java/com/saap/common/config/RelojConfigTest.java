package com.saap.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RelojConfigTest {

    @Test
    void sinValorUsaElRelojDelSistema() {
        Clock reloj = new RelojConfig().reloj("");

        assertThat(Math.abs(reloj.instant().toEpochMilli() - Instant.now().toEpochMilli())).isLessThan(5_000);
    }

    @Test
    void conUnInstanteIsoElRelojQuedaFijoEnEseMomento() {
        Clock reloj = new RelojConfig().reloj("2026-11-17T20:15:00Z");

        assertThat(reloj.instant()).isEqualTo(Instant.parse("2026-11-17T20:15:00Z"));
        assertThat(reloj.instant()).isEqualTo(reloj.instant()); // no avanza
    }

    @Test
    void unValorQueNoEsUnInstanteIsoFallaAlArrancarConUnMensajeClaro() {
        assertThatThrownBy(() -> new RelojConfig().reloj("martes 17"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("saap.reloj.fijo");
    }
}
