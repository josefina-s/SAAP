package com.saap.planificacion.model;

import com.saap.planificacion.excepcion.SolicitudPlanInvalidaException;

import java.util.Arrays;

// Coincide con el CHECK de replanificacion.motivo: por que se replanifico.
public enum MotivoReplanificacion {
    DESVIO,
    SESION_NO_CUMPLIDA,
    CAMBIO_DISPONIBILIDAD,
    CAMBIO_EVALUACION,
    SOLICITUD_USUARIO;

    // Interpreta el parametro ?motivo= de la API. Sin valor, la replanificacion la pidio el estudiante.
    public static MotivoReplanificacion de(String texto) {
        if (texto == null || texto.isBlank()) {
            return SOLICITUD_USUARIO;
        }
        return Arrays.stream(values()).filter(m -> m.name().equals(texto)).findFirst()
            .orElseThrow(() -> new SolicitudPlanInvalidaException(
                "Motivo invalido: debe ser uno de " + Arrays.toString(values()) + " (por defecto, SOLICITUD_USUARIO)"));
    }
}
