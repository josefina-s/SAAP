package com.saap.material.rag;

// El servicio de embeddings no se pudo usar: falta la API key, no hay conexion, la API respondio
// un error o devolvio algo inesperado. Quien llama decide que hacer (por ejemplo, dejar el
// material "sin indexar" para reintentar, o avisarle al estudiante en el chat).
public class EmbeddingsNoDisponibleException extends RuntimeException {

    public EmbeddingsNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public EmbeddingsNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
