package com.saap.academico.excepcion;

// La unidad no existe en esa materia (o la materia es de otro usuario).
public class UnidadNoEncontradaException extends RuntimeException {

    public UnidadNoEncontradaException(Integer id) {
        super("No se encontro la unidad " + id);
    }
}
