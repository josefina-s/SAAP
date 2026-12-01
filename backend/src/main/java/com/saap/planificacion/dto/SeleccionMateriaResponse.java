package com.saap.planificacion.dto;

import java.util.List;

// Lo que incluye un plan personalizado, por materia: sus temas. En una materia
// sin unidades cargadas, "unidades" va vacia.
public record SeleccionMateriaResponse(
    Integer materiaId,
    String materiaNombre,
    List<UnidadElegida> unidades
) {

    public record UnidadElegida(Integer id, String nombre) {
    }
}
