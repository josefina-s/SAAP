package com.saap.academico.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "unidad")
public class Unidad {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "materia_id", nullable = false)
    private Materia materia;

    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(nullable = false)
    private Short orden;

    @Column(nullable = false)
    private Short progreso = 0;

    // Horas que lleva estudiar la unidad segun el estudiante. Es opcional: si es
    // null el motor de planificacion usa las horas base configuradas.
    @Column(name = "horas_estimadas")
    private BigDecimal horasEstimadas;

    protected Unidad() {
        // constructor vacio requerido por JPA
    }

    public Unidad(String nombre, Short orden) {
        this.nombre = nombre;
        this.orden = orden;
    }

    public Unidad(String nombre, Short orden, BigDecimal horasEstimadas) {
        this(nombre, orden);
        this.horasEstimadas = horasEstimadas;
    }

    public Integer getId() {
        return id;
    }

    public Materia getMateria() {
        return materia;
    }

    public void setMateria(Materia materia) {
        this.materia = materia;
    }

    public String getNombre() {
        return nombre;
    }

    public Short getOrden() {
        return orden;
    }

    public void setOrden(Short orden) {
        this.orden = orden;
    }

    public Short getProgreso() {
        return progreso;
    }

    public void setProgreso(Short progreso) {
        this.progreso = progreso;
    }

    public BigDecimal getHorasEstimadas() {
        return horasEstimadas;
    }

    public void setHorasEstimadas(BigDecimal horasEstimadas) {
        this.horasEstimadas = horasEstimadas;
    }
}
