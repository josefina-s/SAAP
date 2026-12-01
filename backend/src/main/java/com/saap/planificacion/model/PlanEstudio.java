package com.saap.planificacion.model;

import com.saap.planificacion.motor.TipoPlan;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Plan de estudio de un usuario (CU-03). A lo sumo uno ACTIVO por usuario
// (lo garantiza un indice unico en la base). Cuando se confirma un plan
// nuevo, el anterior pasa a REEMPLAZADO.
@Entity
@Table(name = "plan_estudio")
public class PlanEstudio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "usuario_id", nullable = false)
    private Integer usuarioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoPlan tipo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlcancePlan alcance = AlcancePlan.AUTOMATICO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoPlan estado;

    // Control de concurrencia: JPA lo incrementa en cada modificacion y falla si dos
    // modificaciones simultaneas parten de la misma version.
    @jakarta.persistence.Version
    private Long version;

    // Cuando el plan paso a DESCARTADO o FINALIZADO (UTC).
    @Column(name = "fecha_cierre")
    private LocalDateTime fechaCierre;

    // En UTC, como todas las fechas con hora que se guardan.
    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    @Column(name = "objetivo_horas_diarias")
    private BigDecimal objetivoHorasDiarias;

    @Column(name = "objetivo_horas_semanales")
    private BigDecimal objetivoHorasSemanales;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("fechaInicio ASC")
    private List<ActividadPlanificada> actividades = new ArrayList<>();

    // Topes de horas que pidio el estudiante (opcionales). Se guardan para poder
    // replanificar con los mismos limites.
    @Column(name = "tope_horas_diarias")
    private BigDecimal topeHorasDiarias;

    @Column(name = "tope_horas_semanales")
    private BigDecimal topeHorasSemanales;

    // Las unidades que incluye el plan y su evaluacion objetivo. En un plan PERSONALIZADO
    // es lo que eligio el estudiante; en uno AUTOMATICO es lo que se incluyo al generarlo.
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PlanUnidad> unidades = new ArrayList<>();

    protected PlanEstudio() {
        // constructor vacio requerido por JPA
    }

    public PlanEstudio(Integer usuarioId, TipoPlan tipo, LocalDateTime fechaCreacion, LocalDate fechaInicio, LocalDate fechaFin) {
        this.usuarioId = usuarioId;
        this.tipo = tipo;
        this.estado = EstadoPlan.ACTIVO;
        this.fechaCreacion = fechaCreacion;
        this.fechaInicio = fechaInicio;
        this.fechaFin = fechaFin;
    }

    // Plan PERSONALIZADO: incluye solo lo que eligio el estudiante (ver selecciones).
    public static PlanEstudio personalizado(Integer usuarioId, TipoPlan tipo, LocalDateTime fechaCreacion, LocalDate fechaInicio, LocalDate fechaFin) {
        PlanEstudio plan = new PlanEstudio(usuarioId, tipo, fechaCreacion, fechaInicio, fechaFin);
        plan.alcance = AlcancePlan.PERSONALIZADO;
        return plan;
    }

    public Integer getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public TipoPlan getTipo() {
        return tipo;
    }

    public AlcancePlan getAlcance() {
        return alcance;
    }

    public List<PlanUnidad> getUnidades() {
        return unidades;
    }

    public void agregarUnidad(PlanUnidad unidad) {
        unidad.setPlan(this);
        unidades.add(unidad);
    }

    public BigDecimal getTopeHorasDiarias() {
        return topeHorasDiarias;
    }

    public BigDecimal getTopeHorasSemanales() {
        return topeHorasSemanales;
    }

    public void setTopes(BigDecimal horasDiarias, BigDecimal horasSemanales) {
        this.topeHorasDiarias = horasDiarias;
        this.topeHorasSemanales = horasSemanales;
    }

    public Long getVersion() {
        return version;
    }

    public LocalDateTime getFechaCierre() {
        return fechaCierre;
    }

    // Cierra el plan (DESCARTADO o FINALIZADO) guardando cuando fue.
    public void cerrar(EstadoPlan estadoFinal, LocalDateTime fechaUtc) {
        this.estado = estadoFinal;
        this.fechaCierre = fechaUtc;
    }

    public EstadoPlan getEstado() {
        return estado;
    }

    public void setEstado(EstadoPlan estado) {
        this.estado = estado;
    }

    public LocalDateTime getFechaCreacion() {
        return fechaCreacion;
    }

    public LocalDate getFechaInicio() {
        return fechaInicio;
    }

    public LocalDate getFechaFin() {
        return fechaFin;
    }

    public void setFechaFin(LocalDate fechaFin) {
        this.fechaFin = fechaFin;
    }

    public BigDecimal getObjetivoHorasDiarias() {
        return objetivoHorasDiarias;
    }

    public BigDecimal getObjetivoHorasSemanales() {
        return objetivoHorasSemanales;
    }

    public void setObjetivos(BigDecimal horasDiarias, BigDecimal horasSemanales) {
        this.objetivoHorasDiarias = horasDiarias;
        this.objetivoHorasSemanales = horasSemanales;
    }

    public List<ActividadPlanificada> getActividades() {
        return actividades;
    }

    public void agregarActividad(ActividadPlanificada actividad) {
        actividad.setPlan(this);
        actividades.add(actividad);
    }
}
