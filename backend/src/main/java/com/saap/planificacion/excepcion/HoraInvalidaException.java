package com.saap.planificacion.excepcion;

// Las horas de un bloque no son validas: la de fin debe ser posterior a la de inicio (tambien
// lo exige el CHECK de la base, pero se valida antes para dar un mensaje claro) o, si el horario
// cruza la medianoche, no puede durar mas de 12 horas.
public class HoraInvalidaException extends RuntimeException {

    public HoraInvalidaException() {
        super("La hora de fin debe ser posterior a la hora de inicio");
    }

    public HoraInvalidaException(String mensaje) {
        super(mensaje);
    }
}
