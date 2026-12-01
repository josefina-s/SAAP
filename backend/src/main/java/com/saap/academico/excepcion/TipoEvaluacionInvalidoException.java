package com.saap.academico.excepcion;

// El tipo de evaluacion debe ser uno de los valores fijos: PARCIAL, FINAL, TP o ENTREGA.
public class TipoEvaluacionInvalidoException extends RuntimeException {

    public TipoEvaluacionInvalidoException(String tipo) {
        super("El tipo de evaluacion debe ser PARCIAL, FINAL, TP o ENTREGA, no " + tipo);
    }
}
