package com.saap.common.util;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

// Las fechas se guardan en UTC y se muestran en la zona del estudiante
// (ver CLAUDE.md). Estos metodos hacen la conversion en un solo lugar.
public final class ZonaHoraria {

    public static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");

    private ZonaHoraria() {
    }

    // Hora actual en Buenos Aires, segun el reloj recibido (en los tests es un reloj fijo).
    public static LocalDateTime ahoraLocal(Clock reloj) {
        return LocalDateTime.now(reloj.withZone(BUENOS_AIRES));
    }

    // De hora de Buenos Aires a UTC (para guardar en la base).
    public static LocalDateTime aUtc(LocalDateTime local) {
        return local.atZone(BUENOS_AIRES).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    // De UTC (como viene de la base) a hora de Buenos Aires (para mostrar).
    public static LocalDateTime aLocal(LocalDateTime utc) {
        return utc.atZone(ZoneOffset.UTC).withZoneSameInstant(BUENOS_AIRES).toLocalDateTime();
    }
}
