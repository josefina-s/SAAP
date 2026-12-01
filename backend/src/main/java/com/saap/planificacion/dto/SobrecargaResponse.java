package com.saap.planificacion.dto;

// Minutos que faltan para llegar preparado a una evaluacion.
public record SobrecargaResponse(Integer evaluacionId, String evaluacionTitulo, int faltanteMinutos) {
}
