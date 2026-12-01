package com.saap.material.dto;

// Resumen del corpus de conocimiento del estudiante: cuantos materiales tiene y cuantos
// fragmentos (pedazos de texto con su vector) en total.
public record CorpusResponse(long materiales, long fragmentos) {
}
