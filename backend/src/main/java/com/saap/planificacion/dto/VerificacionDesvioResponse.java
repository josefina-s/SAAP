package com.saap.planificacion.dto;

// Resultado de POST /api/planes/verificar-desvio: si el plan se replanifico solo y un resumen
// ("<por que>. Se agregaron N y se quitaron M"), que el frontend muestra tal cual.
public record VerificacionDesvioResponse(boolean replanificado, String resumen) {
}
