package com.saap.material.model;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

// Un material de estudio, en MongoDB (coleccion "materiales", ver docs/04-modelo-mongodb.md).
// usuario_id, materia_id y unidad_id son referencias logicas a ids de PostgreSQL: Mongo no las
// valida, asi que el servicio siempre comprueba que la materia sea del usuario autenticado.
@Document(collection = "materiales")
@CompoundIndex(name = "usuario_materia", def = "{'usuario_id': 1, 'materia_id': 1}")
public class Material {

    @Id
    private String id;

    @Field("usuario_id")
    private Integer usuarioId;

    @Field("materia_id")
    private Integer materiaId;

    @Field("unidad_id")
    private Integer unidadId;

    private TipoMaterial tipo;

    private String titulo;

    // En UTC, como todas las fechas que se guardan (se muestra en hora de Buenos Aires).
    @Field("fecha_carga")
    private LocalDateTime fechaCarga;

    private List<String> tags = new ArrayList<>();

    // Solo si tipo = ARCHIVO
    private ArchivoMaterial archivo;

    // Solo si tipo = VIDEO o ENLACE
    private EnlaceMaterial enlace;

    // RAG: estado del archivo respecto del corpus de conocimiento (null en los enlaces y videos).
    // Se guarda como texto para poder leer tambien los nombres viejos (ver EstadoIndexado.desdeGuardado).
    private String indexado;

    // Por que fallo el agregado al corpus (solo con ERROR).
    @Field("indexado_motivo")
    private String motivoIndexado;

    // Cuantos fragmentos tiene en el corpus (solo con EN_CORPUS).
    @Field("cantidad_fragmentos")
    private Integer cantidadFragmentos;

    public Material() {
        // constructor vacio requerido por Spring Data
    }

    public Material(Integer usuarioId, Integer materiaId, Integer unidadId, TipoMaterial tipo, String titulo,
                    LocalDateTime fechaCarga, List<String> tags) {
        this.usuarioId = usuarioId;
        this.materiaId = materiaId;
        this.unidadId = unidadId;
        this.tipo = tipo;
        this.titulo = titulo;
        this.fechaCarga = fechaCarga;
        this.tags = tags;
    }

    public String getId() {
        return id;
    }

    public Integer getUsuarioId() {
        return usuarioId;
    }

    public Integer getMateriaId() {
        return materiaId;
    }

    public Integer getUnidadId() {
        return unidadId;
    }

    public TipoMaterial getTipo() {
        return tipo;
    }

    public String getTitulo() {
        return titulo;
    }

    public LocalDateTime getFechaCarga() {
        return fechaCarga;
    }

    public List<String> getTags() {
        return tags;
    }

    public ArchivoMaterial getArchivo() {
        return archivo;
    }

    public void setArchivo(ArchivoMaterial archivo) {
        this.archivo = archivo;
    }

    public EstadoIndexado getIndexado() {
        return EstadoIndexado.desdeGuardado(indexado);
    }

    public String getMotivoIndexado() {
        return motivoIndexado;
    }

    public Integer getCantidadFragmentos() {
        return cantidadFragmentos;
    }

    public void marcarIndexado(EstadoIndexado estado, String motivo, Integer cantidadFragmentos) {
        this.indexado = estado == null ? null : estado.name();
        this.motivoIndexado = motivo;
        this.cantidadFragmentos = cantidadFragmentos;
    }

    public EnlaceMaterial getEnlace() {
        return enlace;
    }

    public void setEnlace(EnlaceMaterial enlace) {
        this.enlace = enlace;
    }
}
