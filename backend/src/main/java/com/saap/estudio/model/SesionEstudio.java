package com.saap.estudio.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.LocalDateTime;

// Una sesion de estudio (CU-07). La tabla no tiene usuario_id: la sesion
// pertenece al dueno de su materia. Guarda solo los ids de materia y de
// actividad planificada (sin relacion JPA) para no acoplar los modulos.
// Las fechas estan en UTC.
@Entity
@Table(name = "sesion_estudio")
public class SesionEstudio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "materia_id", nullable = false)
    private Integer materiaId;

    @Column(name = "actividad_id")
    private Integer actividadId;

    // La unidad que se estudio (opcional): con ella la sesion ajusta el plan.
    @Column(name = "unidad_id")
    private Integer unidadId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ModoSesion modo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoSesion estado;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDateTime fechaInicio;

    @Column(name = "fecha_fin")
    private LocalDateTime fechaFin;

    @Column(name = "duracion_minutos")
    private Integer duracionMinutos;

    @Column(length = 255)
    private String objetivo;

    @Column(name = "objetivo_cumplido")
    private Boolean objetivoCumplido;

    private Short valoracion;

    // Pausa (solo en sesiones EN_CURSO): desde cuando esta en pausa, o null si esta corriendo.
    @Column(name = "pausa_inicio")
    private LocalDateTime pausaInicio;

    // Suma de las pausas ya terminadas, en segundos. No cuentan como tiempo de estudio.
    @Column(name = "segundos_pausados", nullable = false)
    private int segundosPausados;

    protected SesionEstudio() {
        // constructor vacio requerido por JPA
    }

    // Sesion con cronometro: arranca EN_CURSO y se cierra despues.
    public static SesionEstudio iniciar(Integer materiaId, Integer actividadId, ModoSesion modo,
                                        String objetivo, LocalDateTime fechaInicio) {
        return iniciar(materiaId, actividadId, null, modo, objetivo, fechaInicio);
    }

    public static SesionEstudio iniciar(Integer materiaId, Integer actividadId, Integer unidadId, ModoSesion modo,
                                        String objetivo, LocalDateTime fechaInicio) {
        SesionEstudio sesion = new SesionEstudio();
        sesion.materiaId = materiaId;
        sesion.actividadId = actividadId;
        sesion.unidadId = unidadId;
        sesion.modo = modo;
        sesion.estado = EstadoSesion.EN_CURSO;
        sesion.objetivo = objetivo;
        sesion.fechaInicio = fechaInicio;
        return sesion;
    }

    // Estudio externo cargado a mano (flujo alternativo A): ya nace cerrada.
    public static SesionEstudio manual(Integer materiaId, LocalDateTime fechaInicio, LocalDateTime fechaFin,
                                       int duracionMinutos, String objetivo, Boolean objetivoCumplido, Short valoracion) {
        return manual(materiaId, null, fechaInicio, fechaFin, duracionMinutos, objetivo, objetivoCumplido, valoracion);
    }

    public static SesionEstudio manual(Integer materiaId, Integer unidadId, LocalDateTime fechaInicio, LocalDateTime fechaFin,
                                       int duracionMinutos, String objetivo, Boolean objetivoCumplido, Short valoracion) {
        return manual(materiaId, null, unidadId, fechaInicio, fechaFin, duracionMinutos, objetivo, objetivoCumplido, valoracion);
    }

    // Con la actividad planificada que se estudio (opcional).
    public static SesionEstudio manual(Integer materiaId, Integer actividadId, Integer unidadId, LocalDateTime fechaInicio,
                                       LocalDateTime fechaFin, int duracionMinutos, String objetivo, Boolean objetivoCumplido,
                                       Short valoracion) {
        SesionEstudio sesion = new SesionEstudio();
        sesion.materiaId = materiaId;
        sesion.actividadId = actividadId;
        sesion.unidadId = unidadId;
        sesion.modo = ModoSesion.MANUAL;
        sesion.estado = EstadoSesion.FINALIZADA;
        sesion.fechaInicio = fechaInicio;
        sesion.fechaFin = fechaFin;
        sesion.duracionMinutos = duracionMinutos;
        sesion.objetivo = objetivo;
        sesion.objetivoCumplido = objetivoCumplido;
        sesion.valoracion = valoracion;
        return sesion;
    }

    public void cerrar(EstadoSesion estadoFinal, LocalDateTime fechaFin, int duracionMinutos) {
        this.estado = estadoFinal;
        this.fechaFin = fechaFin;
        this.duracionMinutos = duracionMinutos;
    }

    public boolean enPausa() {
        return pausaInicio != null;
    }

    public void pausar(LocalDateTime ahora) {
        this.pausaInicio = ahora;
    }

    // Termina la pausa en curso (si hay una) y la suma a las pausas ya hechas.
    public void reanudar(LocalDateTime ahora) {
        if (pausaInicio != null) {
            segundosPausados += (int) Duration.between(pausaInicio, ahora).toSeconds();
            pausaInicio = null;
        }
    }

    // Segundos de estudio efectivo hasta "ahora": el tiempo transcurrido menos todas las pausas.
    public long segundosActivos(LocalDateTime ahora) {
        long enPausaAhora = pausaInicio == null ? 0 : Duration.between(pausaInicio, ahora).toSeconds();
        return Duration.between(fechaInicio, ahora).toSeconds() - segundosPausados - enPausaAhora;
    }

    // Vuelve a poner en curso una sesion interrumpida. El tiempo que estuvo cerrada cuenta como pausa,
    // asi no se suma como estudio. La valoracion se descarta: se vuelve a pedir al terminar.
    public void retomar(LocalDateTime ahora) {
        segundosPausados += (int) Duration.between(fechaFin, ahora).toSeconds();
        estado = EstadoSesion.EN_CURSO;
        fechaFin = null;
        duracionMinutos = null;
        valoracion = null;
        objetivoCumplido = null;
    }

    public void valorar(Short valoracion, Boolean objetivoCumplido) {
        this.valoracion = valoracion;
        this.objetivoCumplido = objetivoCumplido;
    }

    public Integer getId() {
        return id;
    }

    public Integer getMateriaId() {
        return materiaId;
    }

    public Integer getActividadId() {
        return actividadId;
    }

    public Integer getUnidadId() {
        return unidadId;
    }

    public ModoSesion getModo() {
        return modo;
    }

    public EstadoSesion getEstado() {
        return estado;
    }

    public LocalDateTime getFechaInicio() {
        return fechaInicio;
    }

    public LocalDateTime getFechaFin() {
        return fechaFin;
    }

    public Integer getDuracionMinutos() {
        return duracionMinutos;
    }

    public String getObjetivo() {
        return objetivo;
    }

    public Boolean getObjetivoCumplido() {
        return objetivoCumplido;
    }

    public Short getValoracion() {
        return valoracion;
    }

    public int getSegundosPausados() {
        return segundosPausados;
    }
}
