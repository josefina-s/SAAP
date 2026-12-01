package com.saap.material.rag;

// No se pudo sacar el texto de un archivo: el archivo esta roto, vacio o no se puede leer. El material se sube igual y queda en estado
// ERROR con este mensaje, para reintentar el indexado mas tarde.
public class ExtraccionTextoException extends RuntimeException {

    public ExtraccionTextoException(String mensaje) {
        super(mensaje);
    }

    public ExtraccionTextoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
