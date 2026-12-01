package com.saap.academico.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UnidadRequest(

    @NotBlank(message = "El nombre de la unidad es obligatorio")
    @Size(max = 150, message = "El nombre de la unidad no puede superar los 150 caracteres")
    String nombre,

    @NotNull(message = "El orden de la unidad es obligatorio")
    Short orden,

    // Opcional: horas que lleva estudiar la unidad. Sin dato, el plan usa las horas base.
    @DecimalMin(value = "0.5", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    @DecimalMax(value = "99.9", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    BigDecimal horasEstimadas
) {

    public UnidadRequest(String nombre, Short orden) {
        this(nombre, orden, null);
    }
}
