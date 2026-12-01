package com.saap.academico.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

// CU-02: nueva fecha de una evaluacion (por ejemplo, la catedra corrio el parcial).
// Despues de cambiarla hay que replanificar: el plan se armo con la fecha anterior.
public record FechaEvaluacionRequest(
    @NotNull(message = "La fecha es obligatoria")
    LocalDate fecha
) {
}
