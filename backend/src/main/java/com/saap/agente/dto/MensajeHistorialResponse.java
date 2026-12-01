package com.saap.agente.dto;

import java.time.LocalDateTime;

// Un mensaje del historial de la conversacion (hora de Buenos Aires).
public record MensajeHistorialResponse(String rol, String tipo, String contenido, LocalDateTime fecha) {
}
