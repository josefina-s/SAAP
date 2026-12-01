package com.saap.agente.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// CU-05: lo que el estudiante le escribe al agente.
public record MensajeChatRequest(
    @NotBlank(message = "Escribi un mensaje")
    @Size(max = 1000, message = "El mensaje no puede superar los 1000 caracteres")
    String mensaje
) {
}
