package com.saap.material.rag;

// Un fragmento de un material con su embedding: lo que se guarda en el corpus (AlmacenVectorial,
// en Qdrant) y lo que se busca cuando el estudiante le pregunta algo al agente. Ya no es un
// documento de MongoDB: Mongo conserva solo los materiales y las conversaciones.
// usuario_id, materia_id y unidad_id son referencias logicas a ids de PostgreSQL, y SIEMPRE se
// busca filtrando por usuario_id: un estudiante nunca ve fragmentos de otro.
public class Fragmento {

    private Integer usuarioId;

    private Integer materiaId;

    private Integer unidadId;

    // Material del que salio el fragmento (para citar la fuente y para borrarlo junto con el material).
    private String materialId;

    // Titulo del material, copiado para poder citarlo sin consultar otra coleccion.
    private String titulo;

    // Posicion del fragmento dentro del material (0, 1, 2...).
    private int orden;

    private String texto;

    // El embedding: 512 numeros que representan el significado del texto.
    private float[] vector;

    // Modelo que calculo el vector (por ejemplo "text-embedding-3-small-512").
    private String modelo;

    public Fragmento(Integer usuarioId, Integer materiaId, Integer unidadId, String materialId, String titulo,
                     int orden, String texto, float[] vector, String modelo) {
        this.usuarioId = usuarioId;
        this.materiaId = materiaId;
        this.unidadId = unidadId;
        this.materialId = materialId;
        this.titulo = titulo;
        this.orden = orden;
        this.texto = texto;
        this.vector = vector;
        this.modelo = modelo;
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

    public String getMaterialId() {
        return materialId;
    }

    public String getTitulo() {
        return titulo;
    }

    public int getOrden() {
        return orden;
    }

    public String getTexto() {
        return texto;
    }

    public float[] getVector() {
        return vector;
    }

    public String getModelo() {
        return modelo;
    }
}
