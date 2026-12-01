package com.saap.material.rag;

// La base vectorial (Qdrant) no se pudo usar: no esta levantada, no hay conexion o respondio un
// error. Las operaciones del corpus la traducen a un 503 con un mensaje claro; el chat usa sus
// alternativas de siempre.
public class CorpusNoDisponibleException extends RuntimeException {

    public CorpusNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public CorpusNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
