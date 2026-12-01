package com.saap.estudio.excepcion;

// La sesion no existe o es de otro usuario: el mensaje no distingue los
// casos, igual que en MateriaNoEncontradaException.
public class SesionNoEncontradaException extends RuntimeException {

    public SesionNoEncontradaException(Integer id) {
        super("No se encontro la sesion " + id);
    }
}
