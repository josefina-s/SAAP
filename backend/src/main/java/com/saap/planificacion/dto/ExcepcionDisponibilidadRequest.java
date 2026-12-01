package com.saap.planificacion.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalTime;

// CU-02, flujo alternativo B: excepcion puntual de disponibilidad
// ("este martes no puedo" o "este sabado tengo 2 horas extra").
public record ExcepcionDisponibilidadRequest(

    @NotNull(message = "La fecha es obligatoria")
    LocalDate fecha,

    @NotNull(message = "La hora de inicio es obligatoria")
    LocalTime horaInicio,

    @NotNull(message = "La hora de fin es obligatoria")
    LocalTime horaFin,

    Boolean esDisponible
) {
}
