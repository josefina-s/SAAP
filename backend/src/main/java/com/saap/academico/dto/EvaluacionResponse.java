package com.saap.academico.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record EvaluacionResponse(
    Integer id,
    String tipo,
    String titulo,
    LocalDate fecha,
    Short peso,
    BigDecimal nota
) {

    public static EvaluacionResponse de(com.saap.academico.model.Evaluacion evaluacion) {
        return new EvaluacionResponse(
            evaluacion.getId(),
            evaluacion.getTipo().name(),
            evaluacion.getTitulo(),
            evaluacion.getFecha(),
            evaluacion.getPeso(),
            evaluacion.getNota()
        );
    }
}
