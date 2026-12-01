package com.saap.academico.dto;

import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EvaluacionRequest(

    @NotBlank(message = "El tipo de evaluacion es obligatorio")
    String tipo,

    @NotBlank(message = "El titulo de la evaluacion es obligatorio")
    @Size(max = 150, message = "El titulo no puede superar los 150 caracteres")
    String titulo,

    @NotNull(message = "La fecha de la evaluacion es obligatoria")
    LocalDate fecha,

    Short peso
) {
}
