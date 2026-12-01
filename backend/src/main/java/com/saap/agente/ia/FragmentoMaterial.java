package com.saap.agente.ia;

// Un fragmento del material del estudiante que el sistema encontro para responderle (RAG).
// Es lo unico del material que la IA ve: el titulo del material y el texto del fragmento.
// (Se define aca y no se usa el del paquete material.rag para que la IA no dependa de ese modulo.)
public record FragmentoMaterial(String titulo, String texto) {
}
