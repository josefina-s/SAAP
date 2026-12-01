package com.saap.agente.ia;

import com.saap.planificacion.motor.TipoPlan;

import java.time.LocalDate;
import java.time.LocalTime;

// Resultado de interpretar un mensaje del estudiante (CU-05).
//   intencion: que quiere hacer
//   respuesta: texto del agente para el estudiante (en las acciones, un anuncio breve de
//              lo que se va a hacer; en las consultas, la respuesta con los datos)
//   tipoPlan, fecha, horaInicio, horaFin: parametros de la intencion (pueden ser null)
public record Interpretacion(
    Intencion intencion,
    String respuesta,
    TipoPlan tipoPlan,
    LocalDate fecha,
    LocalTime horaInicio,
    LocalTime horaFin
) {
}
