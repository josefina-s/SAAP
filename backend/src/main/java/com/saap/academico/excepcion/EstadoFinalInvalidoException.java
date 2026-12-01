package com.saap.academico.excepcion;

// El estado final de una materia (al registrar la nota) solo puede ser
// APROBADA o DESAPROBADA.
public class EstadoFinalInvalidoException extends RuntimeException {

    public EstadoFinalInvalidoException(String estado) {
        super("El estado final debe ser APROBADA o DESAPROBADA, no " + estado);
    }
}
