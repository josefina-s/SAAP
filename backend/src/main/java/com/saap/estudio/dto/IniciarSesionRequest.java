package com.saap.estudio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// CU-07 pasos 1 a 3. modo: ESTUDIO o POMODORO. Hay que indicar la materia
// o la actividad planificada (de la que se toma la materia). La unidad
// es opcional: con ella la sesion ajusta el plan; sin ella no.
public record IniciarSesionRequest(
    @NotBlank(message = "Indica el modo de la sesion")
    String modo,
    Integer materiaId,
    Integer actividadId,
    @Size(max = 255, message = "El objetivo no puede superar los 255 caracteres")
    String objetivo,
    // Opcional: la unidad que se va a estudiar. Si se indica la actividad, se toma la de la actividad.
    Integer unidadId
) {

    public IniciarSesionRequest(String modo, Integer materiaId, Integer actividadId, String objetivo) {
        this(modo, materiaId, actividadId, objetivo, null);
    }
}
