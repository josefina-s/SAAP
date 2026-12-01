package com.saap.planificacion.model;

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

// Una fila por cada replanificacion que cambio el plan (tabla replanificacion): cuando fue, quien la
// disparo, por que y cuantas actividades se agregaron, se quitaron o quedaron igual.
@Entity
@Table(name = "replanificacion")
public class RegistroReplanificacion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private PlanEstudio plan;

    // En UTC, como todas las fechas con hora que se guardan.
    @Column(nullable = false)
    private LocalDateTime fecha;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrigenReplanificacion origen;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MotivoReplanificacion motivo;

    private String detalle;

    @Column(name = "cant_agregadas", nullable = false)
    private int cantAgregadas;

    @Column(name = "cant_quitadas", nullable = false)
    private int cantQuitadas;

    @Column(name = "cant_sin_cambios", nullable = false)
    private int cantSinCambios;

    @Column(name = "hay_sobrecarga", nullable = false)
    private boolean haySobrecarga;

    protected RegistroReplanificacion() {
        // constructor vacio requerido por JPA
    }

    public RegistroReplanificacion(PlanEstudio plan, LocalDateTime fecha, OrigenReplanificacion origen, MotivoReplanificacion motivo,
                                   String detalle, int cantAgregadas, int cantQuitadas, int cantSinCambios, boolean haySobrecarga) {
        this.plan = plan;
        this.fecha = fecha;
        this.origen = origen;
        this.motivo = motivo;
        this.detalle = detalle;
        this.cantAgregadas = cantAgregadas;
        this.cantQuitadas = cantQuitadas;
        this.cantSinCambios = cantSinCambios;
        this.haySobrecarga = haySobrecarga;
    }

    public Integer getId() {
        return id;
    }

    public PlanEstudio getPlan() {
        return plan;
    }

    public LocalDateTime getFecha() {
        return fecha;
    }

    public OrigenReplanificacion getOrigen() {
        return origen;
    }

    public MotivoReplanificacion getMotivo() {
        return motivo;
    }

    public String getDetalle() {
        return detalle;
    }

    public int getCantAgregadas() {
        return cantAgregadas;
    }

    public int getCantQuitadas() {
        return cantQuitadas;
    }

    public int getCantSinCambios() {
        return cantSinCambios;
    }

    public boolean isHaySobrecarga() {
        return haySobrecarga;
    }
}
