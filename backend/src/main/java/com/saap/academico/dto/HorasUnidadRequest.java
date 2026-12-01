package com.saap.academico.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;

// Cambia las horas estimadas de una unidad. Si viene vacio (null) se borran y el
// plan vuelve a usar las horas base.
public record HorasUnidadRequest(
    @DecimalMin(value = "0.5", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    @DecimalMax(value = "99.9", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    BigDecimal horasEstimadas
) {
}
