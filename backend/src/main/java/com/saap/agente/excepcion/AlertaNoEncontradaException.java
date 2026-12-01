package com.saap.agente.excepcion;

// La alerta no existe o es de otro usuario (el mensaje no distingue los casos).
public class AlertaNoEncontradaException extends RuntimeException {

    public AlertaNoEncontradaException(Integer id) {
        super("No se encontro la alerta " + id);
    }
}
