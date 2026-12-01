package com.saap.academico.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

// CU-02, flujo normal: alta de materia con unidades y evaluaciones
// conocidas. Las listas pueden venir vacias (se completan despues).
public record MateriaRequest(

    @NotBlank(message = "El nombre de la materia es obligatorio")
    @Size(max = 150, message = "El nombre no puede superar los 150 caracteres")
    String nombre,

    @Size(max = 150, message = "El profesor no puede superar los 150 caracteres")
    String profesor,

    @Min(value = 1, message = "La dificultad debe estar entre 1 y 5")
    @Max(value = 5, message = "La dificultad debe estar entre 1 y 5")
    Short dificultad,

    @Size(max = 20, message = "El periodo no puede superar los 20 caracteres")
    String periodo,

    @Valid
    List<UnidadRequest> unidades,

    @Valid
    List<EvaluacionRequest> evaluaciones
) {
}
