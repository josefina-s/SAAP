package com.saap.material.excepcion;

// El material ya se esta agregando al corpus (otro pedido lo esta procesando): no se puede
// disparar dos veces el mismo material a la vez. Responde 409.
public class IndexadoEnCursoException extends RuntimeException {

    public IndexadoEnCursoException() {
        super("Este material ya se esta agregando a la biblioteca. Esperá a que termine.");
    }
}
