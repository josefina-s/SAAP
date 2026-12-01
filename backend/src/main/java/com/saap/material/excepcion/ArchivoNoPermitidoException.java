package com.saap.material.excepcion;

// CU-08: la extension del archivo no esta entre las admitidas.
public class ArchivoNoPermitidoException extends RuntimeException {

    public ArchivoNoPermitidoException(String extension, String permitidas) {
        super((extension.isEmpty() ? "El archivo no tiene extension" : "No se admiten archivos ." + extension)
            + ". Tipos permitidos: " + permitidas);
    }
}
