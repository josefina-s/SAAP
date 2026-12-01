package com.saap.agente.ia;

import java.util.List;

// Lo que responde la IA cuando se le dan los fragmentos del material del estudiante (RAG).
//   respondida: false si los fragmentos NO contestan la pregunta (entonces el sistema dice que no
//               lo encuentra en el material en vez de mostrar lo que haya escrito la IA)
//   respuesta:  la explicacion, hecha solo con los fragmentos
//   fuentes:    posiciones (desde 0) de los fragmentos que uso, en la lista que se le paso
public record RespuestaMaterial(boolean respondida, String respuesta, List<Integer> fuentes) {
}
