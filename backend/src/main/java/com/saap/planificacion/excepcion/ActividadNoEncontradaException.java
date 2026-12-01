package com.saap.planificacion.excepcion;

// La actividad no existe en el plan activo del usuario.
public class ActividadNoEncontradaException extends RuntimeException {

    public ActividadNoEncontradaException(Integer id) {
        super("No se encontro la actividad " + id + " en el plan activo");
    }
}
