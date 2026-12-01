package com.saap.estudio.excepcion;

// Solo puede haber una sesion con cronometro en curso por estudiante.
public class SesionEnCursoException extends RuntimeException {

    public SesionEnCursoException() {
        super("Ya tenes una sesion en curso. Finalizala o interrumpila antes de iniciar otra");
    }
}
