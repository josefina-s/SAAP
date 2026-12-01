package com.saap.planificacion.motor;

// Tipos de plan de CU-03 (coinciden con el CHECK de plan_estudio.tipo).
// POR_EXAMEN: reparte el estudio dia por dia segun el ritmo que pide cada evaluacion.
// APRENDIZAJE: reparte el estudio en mas dias, con un tope diario.
public enum TipoPlan {
    POR_EXAMEN,
    APRENDIZAJE
}
