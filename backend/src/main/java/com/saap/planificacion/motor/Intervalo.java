package com.saap.planificacion.motor;

import java.time.Duration;
import java.time.LocalDateTime;

// Tramo de tiempo concreto (fecha y hora de inicio y de fin). Se usa para
// los huecos libres y para las sesiones. Siempre dentro de un mismo dia.
public record Intervalo(LocalDateTime inicio, LocalDateTime fin) {

    public long minutos() {
        return Duration.between(inicio, fin).toMinutes();
    }

    // Dos tramos que solo se tocan en un extremo no se superponen.
    public boolean seSuperpone(Intervalo otro) {
        return inicio.isBefore(otro.fin) && otro.inicio.isBefore(fin);
    }
}
