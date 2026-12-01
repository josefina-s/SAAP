package com.saap.material.rag;

import java.util.List;
import org.springframework.stereotype.Service;

// La "R" de RAG (Retrieval): dada la pregunta del estudiante, devuelve los fragmentos de SU
// corpus de conocimiento que mas se le parecen. Pasos:
//   1. Se convierte la pregunta en un vector con el mismo modelo con que se indexo el material.
//   2. Se le pide al AlmacenVectorial (Qdrant) los N fragmentos mas parecidos DEL USUARIO (de una
//      materia, si se indica) que superen el umbral de similitud coseno. La base vectorial hace
//      el filtro por usuario, la comparacion y el orden.
// Si no hay fragmentos por encima del umbral, la lista queda vacia y el agente NO responde el
// tema (dice que no lo encuentra en el material): asi no inventa.
@Service
public class RecuperadorFragmentos {

    private final AlmacenVectorial almacen;
    private final ProveedorEmbeddings embeddings;
    private final ConfiguracionRag config;

    public RecuperadorFragmentos(AlmacenVectorial almacen, ProveedorEmbeddings embeddings, ConfiguracionRag config) {
        this.almacen = almacen;
        this.embeddings = embeddings;
        this.config = config;
    }

    // El estudiante todavia no agrego ningun material a su corpus? (el agente responde distinto en ese caso)
    // Lanza CorpusNoDisponibleException si la base vectorial no responde.
    public boolean corpusVacio(Integer usuarioId) {
        return almacen.contarDeUsuario(usuarioId) == 0;
    }

    // materiaId puede ser null para buscar en todo el corpus del estudiante.
    // Lanza EmbeddingsNoDisponibleException si no se puede calcular el vector de la pregunta y
    // CorpusNoDisponibleException si la base vectorial no responde.
    public List<FragmentoEncontrado> buscar(Integer usuarioId, Integer materiaId, String pregunta) {
        if (pregunta == null || pregunta.isBlank()) {
            return List.of();
        }
        float[] vectorPregunta = embeddings.generar(List.of(pregunta)).get(0);
        return almacen.buscar(usuarioId, materiaId, vectorPregunta, embeddings.modelo(),
            config.getFragmentosPorConsulta(), config.getUmbralSimilitud());
    }
}
