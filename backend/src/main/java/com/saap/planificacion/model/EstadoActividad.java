package com.saap.planificacion.model;

// Coincide con el CHECK de actividad_planificada.estado.
// REPROGRAMADA: la actividad se movio a otro horario en una replanificacion.
public enum EstadoActividad {
    PENDIENTE,
    CUMPLIDA,
    NO_CUMPLIDA,
    REPROGRAMADA
}
