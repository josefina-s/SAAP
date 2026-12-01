package com.saap.estudio.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

// CU-07 flujo alternativo A: estudio externo cargado a mano. fechaInicio
// (hora de Buenos Aires) es opcional: si falta, se asume que termino ahora.
// Hay que indicar la materia o una actividad planificada (de la que se toma la materia).
public record ManualSesionRequest(
    Integer materiaId,
    @NotNull(message = "La duracion es obligatoria")
    @Min(value = 1, message = "La duracion debe ser de al menos 1 minuto")
    @Max(value = 1440, message = "La duracion no puede superar las 24 horas")
    Integer duracionMinutos,
    @NotNull(message = "La valoracion es obligatoria")
    @Min(value = 1, message = "La valoracion debe estar entre 1 y 5")
    @Max(value = 5, message = "La valoracion debe estar entre 1 y 5")
    Short valoracion,
    LocalDateTime fechaInicio,
    @Size(max = 255, message = "El objetivo no puede superar los 255 caracteres")
    String objetivo,
    Boolean objetivoCumplido,
    // Opcional: la unidad que se estudio, de la materia indicada. Sin ella la sesion no ajusta el plan.
    Integer unidadId,
    // Opcional: una actividad pendiente del plan vigente. Si se indica, se toman su materia y su unidad y,
    // como el estudio ya se hizo, la actividad queda cumplida.
    Integer actividadId
) {

    public ManualSesionRequest(Integer materiaId, Integer duracionMinutos, Short valoracion, LocalDateTime fechaInicio,
                               String objetivo, Boolean objetivoCumplido) {
        this(materiaId, duracionMinutos, valoracion, fechaInicio, objetivo, objetivoCumplido, null, null);
    }

    public ManualSesionRequest(Integer materiaId, Integer duracionMinutos, Short valoracion, LocalDateTime fechaInicio,
                               String objetivo, Boolean objetivoCumplido, Integer unidadId) {
        this(materiaId, duracionMinutos, valoracion, fechaInicio, objetivo, objetivoCumplido, unidadId, null);
    }
}
