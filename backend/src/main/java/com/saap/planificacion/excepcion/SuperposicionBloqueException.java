package com.saap.planificacion.excepcion;

// CU-02, excepcion E2: el nuevo bloque (recurrente o de excepcion) se
// superpone con uno ya cargado.
public class SuperposicionBloqueException extends RuntimeException {

    public SuperposicionBloqueException() {
        super("El bloque se superpone con uno ya cargado");
    }
}
