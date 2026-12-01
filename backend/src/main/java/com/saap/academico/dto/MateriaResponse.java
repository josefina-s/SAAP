package com.saap.academico.dto;

import com.saap.academico.model.Materia;

import java.math.BigDecimal;
import java.util.List;

public record MateriaResponse(
    Integer id,
    String nombre,
    String profesor,
    String estado,
    String periodo,
    boolean archivada,
    Short dificultad,
    BigDecimal notaFinal,
    List<UnidadResponse> unidades,
    List<EvaluacionResponse> evaluaciones
) {

    public static MateriaResponse de(Materia materia) {
        return new MateriaResponse(
            materia.getId(),
            materia.getNombre(),
            materia.getProfesor(),
            materia.getEstado().name(),
            materia.getPeriodo(),
            materia.isArchivada(),
            materia.getDificultad(),
            materia.getNotaFinal(),
            materia.getUnidades().stream().map(UnidadResponse::de).toList(),
            materia.getEvaluaciones().stream().map(EvaluacionResponse::de).toList()
        );
    }
}
