package com.saap.material.rag;

import java.util.List;

// Todo acceso al servicio de embeddings pasa por esta interfaz (igual que AgenteIA con Kimi):
// permite cambiar de proveedor sin tocar el resto del RAG y simularlo en los tests, que nunca
// llaman a la API real.
//   - OpenAiEmbeddings: el real (text-embedding-3-small).
//   - EmbeddingsSimulado: determinístico y sin red, para tests y ensayos sin API key.
public interface ProveedorEmbeddings {

    // Un vector por texto, en el mismo orden. Lanza EmbeddingsNoDisponibleException si falla.
    List<float[]> generar(List<String> textos);

    // Identifica el modelo y sus dimensiones. Se guarda junto a cada fragmento: los vectores de
    // modelos distintos no se pueden comparar entre si.
    String modelo();
}
