package com.saap.planificacion.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalTime;

// CU-02: bloque recurrente de la grilla semanal. diaSemana: 1=lunes .. 7=domingo.
public record BloqueRecurrenteRequest(

    @NotNull(message = "El dia de la semana es obligatorio")
    @Min(value = 1, message = "El dia de la semana debe estar entre 1 (lunes) y 7 (domingo)")
    @Max(value = 7, message = "El dia de la semana debe estar entre 1 (lunes) y 7 (domingo)")
    Short diaSemana,

    @NotNull(message = "La hora de inicio es obligatoria")
    LocalTime horaInicio,

    @NotNull(message = "La hora de fin es obligatoria")
    LocalTime horaFin,

    Boolean esDisponible
) {
}
