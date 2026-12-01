package com.saap.material.excepcion;

// Datos que faltan o no son validos al cargar un material (tipo, titulo, materia, archivo...).
public class SolicitudMaterialInvalidaException extends RuntimeException {

    public SolicitudMaterialInvalidaException(String mensaje) {
        super(mensaje);
    }
}
