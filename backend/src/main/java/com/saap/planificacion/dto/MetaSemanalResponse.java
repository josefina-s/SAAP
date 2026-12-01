package com.saap.planificacion.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Meta de una semana en un plan por aprendizaje: cuantas horas estudiar de una
// materia y que unidades avanzar. semana es el lunes de esa semana.
public record MetaSemanalResponse(
    LocalDate semana,
    Integer materiaId,
    String materiaNombre,
    BigDecimal horas,
    List<SeleccionMateriaResponse.UnidadElegida> unidades
) {
}
