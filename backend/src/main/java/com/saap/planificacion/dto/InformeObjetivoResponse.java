package com.saap.planificacion.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

// Viabilidad de preparar una evaluacion (o, en un plan por aprendizaje, una materia):
// horas necesarias, horas disponibles hasta su fecha y lo que falta. estado: OK,
// AJUSTADO (hay que usar mas del 85 % del tiempo disponible) o SOBRECARGA (no alcanza).
// evaluacionId es null en un plan por aprendizaje.
public record InformeObjetivoResponse(
    Integer materiaId,
    String materiaNombre,
    Integer evaluacionId,
    String evaluacionTitulo,
    LocalDate fechaEvaluacion,
    BigDecimal horasNecesarias,
    BigDecimal horasDisponibles,
    BigDecimal horasFaltantes,
    String estado
) {
}
