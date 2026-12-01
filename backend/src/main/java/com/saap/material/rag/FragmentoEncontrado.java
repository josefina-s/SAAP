package com.saap.material.rag;

// Un fragmento que la busqueda considero parecido a la pregunta. Lleva de que material salio
// (materialId y titulo) para que el chat pueda citar la fuente.
//   similitud: coseno entre la pregunta y el fragmento (1 = identicos, 0 = nada en comun)
public record FragmentoEncontrado(
    String materialId,
    String titulo,
    Integer materiaId,
    Integer unidadId,
    int orden,
    String texto,
    double similitud
) {
}
