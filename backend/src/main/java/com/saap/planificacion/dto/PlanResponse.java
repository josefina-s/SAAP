package com.saap.planificacion.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// Plan guardado, con todas sus actividades (incluidas las cumplidas,
// no cumplidas y reprogramadas, para poder mostrar el historial).
// alcance: AUTOMATICO o PERSONALIZADO. En uno personalizado "seleccion" dice que
// materias y temas incluye (en uno automatico va vacia).
// topeHoras*: los topes de estudio que pidio el estudiante (null si no puso).
// metasSemanales: en un plan por aprendizaje, las horas de cada semana segun las
// actividades vigentes (vacia en un plan por examen).
public record PlanResponse(
    Integer id,
    String tipo,
    String alcance,
    String estado,
    LocalDateTime fechaCreacion,
    LocalDate fechaInicio,
    LocalDate fechaFin,
    BigDecimal objetivoHorasDiarias,
    BigDecimal objetivoHorasSemanales,
    BigDecimal topeHorasDiarias,
    BigDecimal topeHorasSemanales,
    List<SeleccionMateriaResponse> seleccion,
    List<MetaSemanalResponse> metasSemanales,
    List<ActividadResponse> actividades,
    // Horas desde ahora en las que las sesiones no se mueven al replanificar (saap.planificador.congelamiento-horas)
    int congelamientoHoras
) {
}
