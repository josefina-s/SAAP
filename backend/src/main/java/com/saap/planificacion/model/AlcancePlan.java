package com.saap.planificacion.model;

// Como se armo el plan (coincide con el CHECK de plan_estudio.alcance).
// AUTOMATICO: todas las materias en curso, con un unico tipo de plan.
// PERSONALIZADO: el estudiante eligio materias y temas, y un tipo por materia.
public enum AlcancePlan {
    AUTOMATICO,
    PERSONALIZADO
}
