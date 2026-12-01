package com.saap.planificacion.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Resultado de CU-03 paso 4: el cronograma propuesto, todavia sin guardar, con el
// informe de viabilidad de cada evaluacion (o materia), los avisos de lo que quedo
// afuera y, en un plan por aprendizaje, las metas de cada semana.
// Igual que en PlanResponse, en un plan personalizado "seleccion" detalla lo elegido.
public record PropuestaPlanResponse(
    String tipo,
    String alcance,
    LocalDate fechaInicio,
    LocalDate fechaFin,
    BigDecimal objetivoHorasDiarias,
    BigDecimal objetivoHorasSemanales,
    List<SeleccionMateriaResponse> seleccion,
    List<ActividadResponse> actividades,
    List<SobrecargaResponse> sobrecargas,
    List<InformeObjetivoResponse> informe,
    List<String> avisos,
    List<MetaSemanalResponse> metasSemanales
) {

    // Propuesta de un plan automatico, sin informe.
    public PropuestaPlanResponse(
        String tipo, LocalDate fechaInicio, LocalDate fechaFin,
        BigDecimal objetivoHorasDiarias, BigDecimal objetivoHorasSemanales,
        List<ActividadResponse> actividades, List<SobrecargaResponse> sobrecargas
    ) {
        this(tipo, "AUTOMATICO", fechaInicio, fechaFin, objetivoHorasDiarias, objetivoHorasSemanales,
            List.of(), actividades, sobrecargas, List.of(), List.of(), List.of());
    }
}
