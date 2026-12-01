package com.saap.planificacion.model;

import com.saap.planificacion.motor.TipoActividad;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// Una sesion de estudio ubicada en un horario concreto dentro de un plan.
// Guarda solo los ids de materia, unidad y evaluacion (sin relacion JPA)
// para no acoplar este modulo con el academico. Las fechas estan en UTC.
@Entity
@Table(name = "actividad_planificada")
public class ActividadPlanificada {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private PlanEstudio plan;

    @Column(name = "materia_id", nullable = false)
    private Integer materiaId;

    @Column(name = "unidad_id")
    private Integer unidadId;

    @Column(name = "evaluacion_id")
    private Integer evaluacionId;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDateTime fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDateTime fechaFin;

    private Short prioridad;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TipoActividad tipo = TipoActividad.ESTUDIO;

    // Por que se puso esta actividad ese dia, en una frase (se muestra en el calendario).
    @Column(length = 255)
    private String motivo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoActividad estado = EstadoActividad.PENDIENTE;

    // La replanificacion que creo esta actividad (null si vino del plan original).
    @Column(name = "replanificacion_id")
    private Integer replanificacionId;

    // Cuando cambio de estado por ultima vez (UTC); null si sigue como se creo.
    @Column(name = "fecha_estado")
    private LocalDateTime fechaEstado;

    protected ActividadPlanificada() {
        // constructor vacio requerido por JPA
    }

    public ActividadPlanificada(Integer materiaId, Integer unidadId, Integer evaluacionId,
                                LocalDateTime fechaInicio, LocalDateTime fechaFin, Short prioridad) {
        this.materiaId = materiaId;
        this.unidadId = unidadId;
        this.evaluacionId = evaluacionId;
        this.fechaInicio = fechaInicio;
        this.fechaFin = fechaFin;
        this.prioridad = prioridad;
    }

    public ActividadPlanificada(Integer materiaId, Integer unidadId, Integer evaluacionId,
                                LocalDateTime fechaInicio, LocalDateTime fechaFin, Short prioridad,
                                TipoActividad tipo, String motivo) {
        this(materiaId, unidadId, evaluacionId, fechaInicio, fechaFin, prioridad);
        this.tipo = tipo;
        this.motivo = motivo;
    }

    public Integer getId() {
        return id;
    }

    public PlanEstudio getPlan() {
        return plan;
    }

    public void setPlan(PlanEstudio plan) {
        this.plan = plan;
    }

    public Integer getMateriaId() {
        return materiaId;
    }

    public Integer getUnidadId() {
        return unidadId;
    }

    public Integer getEvaluacionId() {
        return evaluacionId;
    }

    public LocalDateTime getFechaInicio() {
        return fechaInicio;
    }

    public LocalDateTime getFechaFin() {
        return fechaFin;
    }

    public Short getPrioridad() {
        return prioridad;
    }

    public TipoActividad getTipo() {
        return tipo;
    }

    public String getMotivo() {
        return motivo;
    }

    public EstadoActividad getEstado() {
        return estado;
    }

    public Integer getReplanificacionId() {
        return replanificacionId;
    }

    public void setReplanificacionId(Integer replanificacionId) {
        this.replanificacionId = replanificacionId;
    }

    public LocalDateTime getFechaEstado() {
        return fechaEstado;
    }

    // Cambia el estado y guarda cuando (hora del servidor, UTC).
    public void setEstado(EstadoActividad estado) {
        setEstado(estado, LocalDateTime.now(java.time.ZoneOffset.UTC));
    }

    public void setEstado(EstadoActividad estado, LocalDateTime fechaUtc) {
        this.fechaEstado = fechaUtc;
        this.estado = estado;
    }
}
