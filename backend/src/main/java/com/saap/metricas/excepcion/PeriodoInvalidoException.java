package com.saap.metricas.excepcion;

// El periodo pedido al dashboard no tiene sentido (desde posterior a hasta)
// o es demasiado largo para dibujarlo.
public class PeriodoInvalidoException extends RuntimeException {

    public PeriodoInvalidoException(String mensaje) {
        super(mensaje);
    }
}
