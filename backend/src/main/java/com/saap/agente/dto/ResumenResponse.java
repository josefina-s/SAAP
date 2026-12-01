package com.saap.agente.dto;

import com.saap.metricas.dto.DashboardResponse;

// Resumen academico personalizado (CU-10). Siempre incluye las metricas del dashboard:
// si la IA falla (E2) o faltan datos (E1), esas metricas son lo que se le ofrece al estudiante.
//   resumen: el texto de la IA, o null si no se pudo generar
//   generadoConIA: si el texto lo redacto el asistente
//   datosInsuficientes: E1, no hay actividad suficiente para resumir
//   mensaje: la explicacion cuando no hay resumen
public record ResumenResponse(
    String resumen,
    boolean generadoConIA,
    boolean datosInsuficientes,
    String mensaje,
    DashboardResponse dashboard
) {
}
