package com.saap.academico.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// Alta de una unidad en una materia que ya existe. El orden no se pide: la unidad
// nueva queda al final de la lista. Las horas estimadas son opcionales.
public record NuevaUnidadRequest(
    @NotBlank(message = "El nombre de la unidad es obligatorio")
    @Size(max = 150, message = "El nombre de la unidad no puede superar los 150 caracteres")
    String nombre,

    @DecimalMin(value = "0.5", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    @DecimalMax(value = "99.9", message = "Las horas estimadas deben estar entre 0,5 y 99,9")
    BigDecimal horasEstimadas
) {

    public NuevaUnidadRequest(String nombre) {
        this(nombre, null);
    }
}
