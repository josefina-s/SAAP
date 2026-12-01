package com.saap.planificacion.excepcion;

// Tipo de plan o de evento desconocido, o una actividad que no admite el
// cambio pedido.
public class SolicitudPlanInvalidaException extends RuntimeException {

    public SolicitudPlanInvalidaException(String mensaje) {
        super(mensaje);
    }
}
