package com.saap.planificacion.excepcion;

// No hay plan activo (o el plan pedido no existe o es de otro usuario: el
// mensaje no distingue los casos, igual que en MateriaNoEncontradaException).
public class PlanNoEncontradoException extends RuntimeException {

    public PlanNoEncontradoException() {
        super("No se encontro un plan de estudio activo");
    }

    // Para las rutas que piden un plan puntual (cualquier estado): el mensaje no habla de "activo".
    public PlanNoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
