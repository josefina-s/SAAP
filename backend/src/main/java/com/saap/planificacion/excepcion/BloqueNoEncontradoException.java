package com.saap.planificacion.excepcion;

public class BloqueNoEncontradoException extends RuntimeException {

    public BloqueNoEncontradoException(Integer id) {
        super("No se encontro el bloque de disponibilidad " + id);
    }
}
