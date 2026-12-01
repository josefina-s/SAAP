package com.saap.material.excepcion;

// El material no existe o es de otro usuario (el mensaje no distingue los dos casos, igual que en las materias).
public class MaterialNoEncontradoException extends RuntimeException {

    public MaterialNoEncontradoException(String id) {
        super("No se encontro el material " + id);
    }

    public MaterialNoEncontradoException(String id, String motivo) {
        super("No se encontro el material " + id + ": " + motivo);
    }
}
