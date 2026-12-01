package com.saap.agente.ia;

// La IA no pudo responder: no hay API key, no hay conexion, se paso el tiempo, la
// API devolvio un error o la respuesta no se pudo entender. Quien llama aplica el
// fallback del caso de uso (CU-05, CU-06 o CU-10). Nunca se muestra el detalle al
// estudiante: va al log y al estado del agente.
public class AgenteNoDisponibleException extends RuntimeException {

    public AgenteNoDisponibleException(String mensaje) {
        super(mensaje);
    }

    public AgenteNoDisponibleException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
