package com.saap.academico.excepcion;

// La evaluacion no existe en esa materia (o la materia es de otro usuario).
public class EvaluacionNoEncontradaException extends RuntimeException {

    public EvaluacionNoEncontradaException(Integer id) {
        super("No se encontro la evaluacion " + id);
    }
}
