package com.saap.planificacion.excepcion;

// CU-03 excepcion E2: falta informacion minima para generar el plan
// (materias, disponibilidad o evaluaciones). El mensaje dice que cargar.
public class InformacionInsuficienteException extends RuntimeException {

    public InformacionInsuficienteException(String mensaje) {
        super(mensaje);
    }
}
