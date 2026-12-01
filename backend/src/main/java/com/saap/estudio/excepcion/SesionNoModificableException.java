package com.saap.estudio.excepcion;

// La operacion no corresponde al estado de la sesion (por ejemplo,
// finalizar una sesion que ya estaba cerrada o valorar una en curso).
public class SesionNoModificableException extends RuntimeException {

    public SesionNoModificableException(String mensaje) {
        super(mensaje);
    }
}
