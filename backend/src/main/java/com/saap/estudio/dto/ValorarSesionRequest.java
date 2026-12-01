package com.saap.estudio.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// CU-07 paso 6: valoracion de productividad (1 a 5) y si cumplio el objetivo.
public record ValorarSesionRequest(
    @NotNull(message = "La valoracion es obligatoria")
    @Min(value = 1, message = "La valoracion debe estar entre 1 y 5")
    @Max(value = 5, message = "La valoracion debe estar entre 1 y 5")
    Short valoracion,
    Boolean objetivoCumplido
) {
}
