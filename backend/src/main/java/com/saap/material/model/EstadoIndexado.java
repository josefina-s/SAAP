package com.saap.material.model;

// Estado de un archivo respecto del corpus de conocimiento del RAG (ver docs/12-plan-rag.md).
// Solo lo tienen los archivos: los enlaces y videos no tienen texto que indexar.
// El estudiante decide que materiales forman parte del corpus: nada se indexa solo al subirlo.
public enum EstadoIndexado {
    // Esta guardado pero NO esta en el corpus (estado de un archivo recien subido).
    SIN_INDEXAR,
    // Se esta extrayendo su texto y calculando sus vectores (dura unos segundos).
    INDEXANDO,
    // Sus fragmentos estan en el corpus (Qdrant): el agente ya puede buscar en el.
    EN_CORPUS,
    // Fallo la extraccion o los embeddings (sin API key, sin conexion, PDF escaneado...). No esta en el corpus; se puede reintentar.
    ERROR;

    // Lee el estado guardado en MongoDB. Los materiales anteriores al corpus tienen los nombres viejos
    // (PENDIENTE, LISTO, NO_SOPORTADO): se tratan como SIN_INDEXAR, porque sus vectores todavia no estan
    // en Qdrant. El script scripts/migrar_mongo_a_qdrant.py pasa los LISTO a EN_CORPUS al copiar sus vectores.
    public static EstadoIndexado desdeGuardado(String texto) {
        if (texto == null) {
            return null;
        }
        for (EstadoIndexado estado : values()) {
            if (estado.name().equals(texto)) {
                return estado;
            }
        }
        return SIN_INDEXAR;
    }
}
