package com.saap.planificacion.dto;

import java.util.List;

// Propuesta de replanificacion (CU-04 pasos 3 y 4). "actividades" es el
// cronograma restante propuesto; agregadas y eliminadas son la diferencia
// contra las actividades pendientes del plan actual. Trae el mismo informe de
// viabilidad y los mismos avisos que una propuesta nueva.
public record ReplanificacionResponse(
    Integer planId,
    String tipo,
    List<ActividadResponse> actividades,
    List<ActividadResponse> agregadas,
    List<ActividadResponse> eliminadas,
    int sinCambios,
    List<SobrecargaResponse> sobrecargas,
    List<InformeObjetivoResponse> informe,
    List<String> avisos
) {

    public ReplanificacionResponse(
        Integer planId, String tipo, List<ActividadResponse> actividades, List<ActividadResponse> agregadas,
        List<ActividadResponse> eliminadas, int sinCambios, List<SobrecargaResponse> sobrecargas
    ) {
        this(planId, tipo, actividades, agregadas, eliminadas, sinCambios, sobrecargas, List.of(), List.of());
    }
}
