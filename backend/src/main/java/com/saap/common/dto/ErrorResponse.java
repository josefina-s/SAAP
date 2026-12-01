package com.saap.common.dto;

import java.util.List;

// Formato uniforme de error de toda la API (ver CLAUDE.md): {codigo, mensaje, detalles}.
public record ErrorResponse(String codigo, String mensaje, List<String> detalles) {

    public ErrorResponse(String codigo, String mensaje) {
        this(codigo, mensaje, List.of());
    }
}
