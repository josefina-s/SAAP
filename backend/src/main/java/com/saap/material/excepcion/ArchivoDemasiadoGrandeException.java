package com.saap.material.excepcion;

// CU-08 E1: el archivo supera el maximo permitido.
public class ArchivoDemasiadoGrandeException extends RuntimeException {

    public ArchivoDemasiadoGrandeException(int maximoMb) {
        super("El archivo supera el maximo permitido de " + maximoMb + " MB");
    }
}
