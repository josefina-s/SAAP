package com.saap.academico.model;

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
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "materia")
public class Materia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "usuario_id", nullable = false)
    private Integer usuarioId;

    @Column(nullable = false, length = 150)
    private String nombre;

    @Column(length = 150)
    private String profesor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoMateria estado = EstadoMateria.CURSANDO;

    @Column(length = 20)
    private String periodo;

    @Column(nullable = false)
    private boolean archivada = false;

    private Short dificultad;

    @Column(name = "nota_final")
    private BigDecimal notaFinal;

    @OneToMany(mappedBy = "materia", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orden ASC")
    private List<Unidad> unidades = new ArrayList<>();

    @OneToMany(mappedBy = "materia", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("fecha ASC")
    private List<Evaluacion> evaluaciones = new ArrayList<>();

    protected Materia() {
        // constructor vacio requerido por JPA
    }

    public Materia(Integer usuarioId, String nombre, String profesor, Short dificultad, String periodo) {
        this.usuarioId = usuarioId;
        this.nombre = nombre;
        this.profesor = profesor;
        this.dificultad = dificultad;
        this.periodo = periodo;
    }

    public Integer getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getProfesor() {
        return profesor;
    }

    public void setProfesor(String profesor) {
        this.profesor = profesor;
    }

    public EstadoMateria getEstado() {
        return estado;
    }

    public void setEstado(EstadoMateria estado) {
        this.estado = estado;
    }

    public String getPeriodo() {
        return periodo;
    }

    public void setPeriodo(String periodo) {
        this.periodo = periodo;
    }

    public boolean isArchivada() {
        return archivada;
    }

    public void setArchivada(boolean archivada) {
        this.archivada = archivada;
    }

    public Short getDificultad() {
        return dificultad;
    }

    public void setDificultad(Short dificultad) {
        this.dificultad = dificultad;
    }

    public BigDecimal getNotaFinal() {
        return notaFinal;
    }

    public void setNotaFinal(BigDecimal notaFinal) {
        this.notaFinal = notaFinal;
    }

    public List<Unidad> getUnidades() {
        return unidades;
    }

    public List<Evaluacion> getEvaluaciones() {
        return evaluaciones;
    }

    public void agregarUnidad(Unidad unidad) {
        unidad.setMateria(this);
        unidades.add(unidad);
    }

    // Al sacarla de la lista, la unidad se borra de la base (orphanRemoval).
    public void quitarUnidad(Unidad unidad) {
        unidades.remove(unidad);
    }

    // Al sacarla de la lista, la evaluacion se borra de la base (orphanRemoval).
    public void quitarEvaluacion(Evaluacion evaluacion) {
        evaluaciones.remove(evaluacion);
    }

    public void agregarEvaluacion(Evaluacion evaluacion) {
        evaluacion.setMateria(this);
        evaluaciones.add(evaluacion);
    }
}
