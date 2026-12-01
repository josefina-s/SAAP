package com.saap.material.rag;

// El resultado de leer un archivo: su texto y, si hace falta, un aviso para la estudiante (por ejemplo, que muchas
// paginas del PDF son imagenes y no se pudieron leer). El aviso es null cuando no hay nada que advertir.
public record TextoExtraido(String texto, String aviso) {
}
