package com.saap.material.excepcion;

// No se pudo leer o escribir un archivo en la carpeta de uploads.
public class AlmacenamientoException extends RuntimeException {

    public AlmacenamientoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
