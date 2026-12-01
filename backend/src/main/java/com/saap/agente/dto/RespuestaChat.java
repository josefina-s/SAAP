package com.saap.agente.dto;

import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.ReplanificacionResponse;

import java.util.List;

// Respuesta del agente en el chat (CU-05).
//   respuesta: el texto para el estudiante
//   intencion: lo que se entendio (o NO_DISPONIBLE si la IA fallo)
//   generadoConIA: false si el asistente de IA no estuvo disponible y se uso el fallback
//   tipoMensaje: TEXTO, PLAN_SUGERIDO o RESUMEN
//   propuestaPlan / replanificacion: lo que calculo el motor, si corresponde (todavia sin confirmar)
//   acciones: botones sugeridos
//   fuentes: materiales de los que salio la explicacion (solo en CONSULTAR_MATERIAL; si no, vacia)
public record RespuestaChat(
    String respuesta,
    String intencion,
    boolean generadoConIA,
    String tipoMensaje,
    PropuestaPlanResponse propuestaPlan,
    ReplanificacionResponse replanificacion,
    List<AccionSugerida> acciones,
    List<FuenteMaterial> fuentes
) {

    // Casi todas las respuestas no tienen fuentes: este constructor las deja vacias.
    public RespuestaChat(String respuesta, String intencion, boolean generadoConIA, String tipoMensaje,
                         PropuestaPlanResponse propuestaPlan, ReplanificacionResponse replanificacion, List<AccionSugerida> acciones) {
        this(respuesta, intencion, generadoConIA, tipoMensaje, propuestaPlan, replanificacion, acciones, List.of());
    }
}
