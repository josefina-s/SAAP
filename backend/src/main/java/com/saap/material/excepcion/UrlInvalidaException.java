package com.saap.material.excepcion;

// CU-08 E2: la URL del video o enlace no es valida.
public class UrlInvalidaException extends RuntimeException {

    public UrlInvalidaException(String motivo) {
        super("La URL no es valida: " + motivo);
    }
}
