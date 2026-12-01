package com.saap.agente.ia;

import java.util.List;

// UNICA puerta de entrada a la IA (ver CLAUDE.md): todo el sistema le pide cosas al
// agente a traves de esta interfaz, nunca a una API concreta. Asi se puede cambiar de
// proveedor sin tocar el resto, y los tests usan una implementacion falsa: los tests
// nunca llaman a la API real.
//
// Implementaciones: KimiAgenteIA (la API de Moonshot) y AgenteIASimulado (reglas, sin IA,
// para ensayar sin API key). Cualquiera puede fallar con AgenteNoDisponibleException; quien
// llama decide el fallback.
//
// La IA NUNCA calcula el plan: el plan lo calcula el motor de planificacion (decision
// tomada con la autora). La IA interpreta pedidos, explica y redacta. Hay una variante
// donde Kimi calcula el plan, escrita pero comentada, en PlanificacionConKimi.
public interface AgenteIA {

    // CU-05: interpreta el mensaje del estudiante.
    //   contextoJson: los datos academicos del estudiante (la unica fuente de datos de la IA)
    //   historial: los ultimos mensajes de la conversacion
    Interpretacion interpretar(String contextoJson, List<MensajeIA> historial, String mensaje);

    // CU-06: redacta una alerta (mensaje y accion sugerida) a partir de un desvio.
    AlertaRedactada redactarAlerta(DesvioDetectado desvio);

    // CU-10: redacta el resumen academico (logros, problemas y recomendaciones) a
    // partir de las metricas, en JSON.
    String redactarResumen(String datosJson);

    // RAG: explica un tema usando SOLO los fragmentos del material del estudiante que el sistema
    // encontro (ya filtrados por usuario). Si los fragmentos no contestan la pregunta, devuelve
    // respondida = false. Nunca recibe el material completo ni datos de otros estudiantes.
    RespuestaMaterial responderConMaterial(String pregunta, List<FragmentoMaterial> fragmentos);

    EstadoAgente estado();
}
