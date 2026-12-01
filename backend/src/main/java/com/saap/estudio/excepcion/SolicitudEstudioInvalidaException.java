package com.saap.estudio.excepcion;

// Datos de una sesion que no tienen sentido (modo desconocido, falta la
// materia, estudio en el futuro, actividad que ya no esta pendiente...).
public class SolicitudEstudioInvalidaException extends RuntimeException {

    public SolicitudEstudioInvalidaException(String mensaje) {
        super(mensaje);
    }
}
