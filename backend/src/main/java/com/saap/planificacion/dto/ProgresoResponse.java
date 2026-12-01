package com.saap.planificacion.dto;

import com.saap.planificacion.progreso.CalculadorProgreso.Resultado;
import com.saap.planificacion.progreso.ExplicadorProgreso.Explicacion;

import java.util.List;

// Pantalla "Progreso del plan". Las horas van en hora de Buenos Aires.
//  - progreso: estado general, contadores, materias, semanas, actividad reciente y estudio fuera del plan.
//  - replanificaciones: el historial, la mas reciente primero.
//  - viabilidad: solo si el plan esta ACTIVO (se calcula en el momento, sin guardar nada); si no, null.
//  - explicacion: el motivo del estado general y un consejo, en palabras simples (reglas fijas, sin IA);
//    el consejo es null si el plan ya no esta vigente.
public record ProgresoResponse(
    Integer planId,
    String estadoPlan,
    Resultado progreso,
    List<ReplanificacionHistorialResponse> replanificaciones,
    List<InformeObjetivoResponse> viabilidad,
    Explicacion explicacion
) {
}
