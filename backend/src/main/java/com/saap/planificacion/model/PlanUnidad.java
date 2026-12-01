package com.saap.planificacion.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

// Una unidad incluida en un plan y la evaluacion contra la que se planifica
// (null en un plan por aprendizaje). Todas las unidades de una misma materia
// dentro de un plan comparten la misma evaluacion: una evaluacion objetivo por
// materia. Sirve para replanificar sin perder lo que el estudiante eligio.
// Igual que ActividadPlanificada, guarda solo ids (sin relacion JPA con el
// modulo academico).
@Entity
@Table(name = "plan_unidad")
public class PlanUnidad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private PlanEstudio plan;

    @Column(name = "unidad_id", nullable = false)
    private Integer unidadId;

    @Column(name = "evaluacion_id")
    private Integer evaluacionId;

    protected PlanUnidad() {
        // constructor vacio requerido por JPA
    }

    public PlanUnidad(Integer unidadId, Integer evaluacionId) {
        this.unidadId = unidadId;
        this.evaluacionId = evaluacionId;
    }

    public Integer getUnidadId() {
        return unidadId;
    }

    public Integer getEvaluacionId() {
        return evaluacionId;
    }

    // Se usa al replanificar si la evaluacion objetivo ya no es futura (se pasa a la siguiente).
    public void setEvaluacionId(Integer evaluacionId) {
        this.evaluacionId = evaluacionId;
    }

    void setPlan(PlanEstudio plan) {
        this.plan = plan;
    }
}
