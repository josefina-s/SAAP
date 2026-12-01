package com.saap.planificacion.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

// Una materia elegida para un plan personalizado.
// unidadIds: los temas a incluir. Si no se envia (null), entran todas las
// unidades de la materia; si se envia vacia, es un error.
// evaluacionId: la evaluacion para la que se prepara la materia (plan por examen).
// Si no se envia, es la proxima evaluacion futura de la materia.
public record SeleccionMateriaRequest(
    @NotNull(message = "Indica la materia")
    Integer materiaId,
    List<Integer> unidadIds,
    Integer evaluacionId
) {

    public SeleccionMateriaRequest(Integer materiaId, List<Integer> unidadIds) {
        this(materiaId, unidadIds, null);
    }
}
