package com.saap.material.excepcion;

// Se pidio agregar (o quitar) del corpus un material que no tiene texto extraible: un video, un
// enlace o un archivo de un formato que no se lee (Excel, imagenes). Responde 409.
public class MaterialNoIndexableException extends RuntimeException {

    public MaterialNoIndexableException(String mensaje) {
        super(mensaje);
    }
}
