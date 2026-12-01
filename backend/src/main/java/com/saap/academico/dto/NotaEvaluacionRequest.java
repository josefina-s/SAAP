package com.saap.academico.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

// CU-02: nota que el estudiante saco en una evaluacion (0 a 10). Una
// evaluacion con nota ya se rindio: deja de planificarse y entra en las
// estadisticas de notas del dashboard.
public record NotaEvaluacionRequest(
    @NotNull(message = "La nota es obligatoria")
    @DecimalMin(value = "0", message = "La nota debe estar entre 0 y 10")
    @DecimalMax(value = "10", message = "La nota debe estar entre 0 y 10")
    BigDecimal nota
) {
}
