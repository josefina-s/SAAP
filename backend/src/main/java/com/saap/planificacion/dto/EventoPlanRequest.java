package com.saap.planificacion.dto;

import jakarta.validation.constraints.NotBlank;

// Evento que afecta al plan (CU-04). tipo: SESION_NO_CUMPLIDA (requiere
// actividadId), CAMBIO_DISPONIBILIDAD o CAMBIO_EVALUACION (el cambio ya se
// guardo en su modulo; aca solo se pide recalcular).
public record EventoPlanRequest(
    @NotBlank(message = "Indica el tipo de evento")
    String tipo,
    Integer actividadId
) {
}
