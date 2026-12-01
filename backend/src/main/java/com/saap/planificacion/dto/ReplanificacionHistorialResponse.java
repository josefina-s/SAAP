package com.saap.planificacion.dto;

import java.time.LocalDateTime;

// Una fila del historial de replanificaciones de un plan (la fecha va en hora de Buenos Aires).
public record ReplanificacionHistorialResponse(
    Integer id,
    LocalDateTime fecha,
    String origen,
    String motivo,
    String detalle,
    int agregadas,
    int quitadas,
    int sinCambios,
    boolean haySobrecarga
) {
}
