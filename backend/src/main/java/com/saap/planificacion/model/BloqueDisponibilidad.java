package com.saap.planificacion.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalTime;

// Bloque de disponibilidad horaria (CU-02). recurrente=true usa
// dia_semana (1=lunes..7=domingo) y fecha queda null; recurrente=false es
// una excepcion puntual y usa fecha en vez de dia_semana.
@Entity
@Table(name = "bloque_disponibilidad")
public class BloqueDisponibilidad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "usuario_id", nullable = false)
    private Integer usuarioId;

    @Column(nullable = false)
    private boolean recurrente;

    @Column(name = "dia_semana")
    private Short diaSemana;

    private LocalDate fecha;

    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @Column(name = "hora_fin", nullable = false)
    private LocalTime horaFin;

    @Column(name = "es_disponible", nullable = false)
    private boolean esDisponible = true;

    protected BloqueDisponibilidad() {
        // constructor vacio requerido por JPA
    }

    public static BloqueDisponibilidad recurrente(Integer usuarioId, Short diaSemana, LocalTime horaInicio, LocalTime horaFin, boolean esDisponible) {
        BloqueDisponibilidad bloque = new BloqueDisponibilidad();
        bloque.usuarioId = usuarioId;
        bloque.recurrente = true;
        bloque.diaSemana = diaSemana;
        bloque.horaInicio = horaInicio;
        bloque.horaFin = horaFin;
        bloque.esDisponible = esDisponible;
        return bloque;
    }

    public static BloqueDisponibilidad excepcion(Integer usuarioId, LocalDate fecha, LocalTime horaInicio, LocalTime horaFin, boolean esDisponible) {
        BloqueDisponibilidad bloque = new BloqueDisponibilidad();
        bloque.usuarioId = usuarioId;
        bloque.recurrente = false;
        bloque.fecha = fecha;
        bloque.horaInicio = horaInicio;
        bloque.horaFin = horaFin;
        bloque.esDisponible = esDisponible;
        return bloque;
    }

    public Integer getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public boolean isRecurrente() {
        return recurrente;
    }

    public Short getDiaSemana() {
        return diaSemana;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public LocalTime getHoraInicio() {
        return horaInicio;
    }

    public LocalTime getHoraFin() {
        return horaFin;
    }

    public boolean isEsDisponible() {
        return esDisponible;
    }

    public boolean seSuperponeCon(LocalTime otraHoraInicio, LocalTime otraHoraFin) {
        return horaInicio.isBefore(otraHoraFin) && otraHoraInicio.isBefore(horaFin);
    }
}
