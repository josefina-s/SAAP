package com.saap.academico.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// CU-02: el estudiante actualiza cuanto avanzo en una unidad (0 a 100).
// Ese avance lo usan el motor de planificacion (horas que faltan) y el
// dashboard (progreso por materia).
public record ProgresoUnidadRequest(
    @NotNull(message = "El progreso es obligatorio")
    @Min(value = 0, message = "El progreso debe estar entre 0 y 100")
    @Max(value = 100, message = "El progreso debe estar entre 0 y 100")
    Short progreso
) {
}
