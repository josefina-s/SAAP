package com.saap.agente.ia;

// Lo que el estudiante quiere hacer, segun lo interpreta el agente. La IA solo
// clasifica el pedido: lo que se ejecuta (calcular el plan, cargar una excepcion
// de disponibilidad...) lo hace siempre el backend, con sus propias validaciones.
public enum Intencion {
    // Armar una propuesta de plan nueva (con tipoPlan).
    GENERAR_PLAN,
    // Recalcular el plan activo con la disponibilidad actual.
    REPLANIFICAR,
    // "El martes no puedo": cargar una excepcion que bloquea tiempo (con fecha).
    BLOQUEAR_DIA,
    // "El sabado tengo libre de 10 a 14": cargar tiempo extra (con fecha y horas).
    AGREGAR_TIEMPO,
    // Una pregunta sobre sus datos academicos (fechas, progreso, plan, horas...).
    CONSULTAR,
    // Pide un resumen de como viene evolucionando (CU-10).
    RESUMEN,
    // Pide que le expliquen, definan o resuman un tema: se busca en el material que subio el
    // estudiante (RAG, ver docs/12-plan-rag.md) y se responde solo con eso, citando la fuente.
    CONSULTAR_MATERIAL,
    // Resolver tareas y ejercicios, o cualquier tema ajeno a la planificacion y al estudio de sus
    // materias (recetas, codigo, salud...): el agente no es tutor ni asistente general (CU-05, flujo A).
    FUERA_DE_ALCANCE,
    // Saludos, aclaraciones y charla en general sobre la planificacion.
    CONVERSAR
}
