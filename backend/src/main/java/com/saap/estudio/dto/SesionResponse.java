package com.saap.estudio.dto;

import java.time.LocalDateTime;

// Las horas estan en hora de Buenos Aires. segundosTranscurridos solo viene
// en las sesiones EN_CURSO: el navegador arma el cronometro con ese valor
// (y no con fechaInicio) para no depender de la zona horaria de la maquina; ese valor
// NO incluye el tiempo en pausa. enPausa indica si el cronometro esta detenido.
// sePuedeRetomar es true en una sesion interrumpida hace poco, que todavia se puede
// volver a poner en curso.
public record SesionResponse(
    Integer id,
    Integer materiaId,
    String materiaNombre,
    Integer actividadId,
    String modo,
    String estado,
    LocalDateTime fechaInicio,
    LocalDateTime fechaFin,
    Integer duracionMinutos,
    Long segundosTranscurridos,
    String objetivo,
    Boolean objetivoCumplido,
    Short valoracion,
    boolean enPausa,
    boolean sePuedeRetomar
) {
}
