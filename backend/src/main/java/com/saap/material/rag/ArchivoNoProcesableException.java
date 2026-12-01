package com.saap.material.rag;

// El archivo se pudo abrir pero no se puede usar para el corpus por una razon que el estudiante puede
// resolver (es demasiado largo, esta protegido con contrasena). A diferencia de ExtraccionTextoException,
// su mensaje esta escrito para el estudiante y se le muestra tal cual.
public class ArchivoNoProcesableException extends ExtraccionTextoException {

    public ArchivoNoProcesableException(String mensajeParaElEstudiante) {
        super(mensajeParaElEstudiante);
    }

    public ArchivoNoProcesableException(String mensajeParaElEstudiante, Throwable causa) {
        super(mensajeParaElEstudiante, causa);
    }
}
