package com.saap.agente.dto;

import java.util.Map;

// Un boton que el agente le ofrece al estudiante en el chat. El agente nunca modifica
// un plan por su cuenta: confirmar un plan, aplicar cambios o deshacer una excepcion
// los hace el estudiante con este boton, que llama a la API de siempre.
//   codigo: CONFIRMAR_PLAN, CONFIRMAR_CAMBIOS, DESHACER_EXCEPCION, VER_PLAN, IR_PLAN, IR_DASHBOARD o IR_MATERIAL
//   datos: lo que hace falta para la accion (el tipo de plan, el id del plan o del bloque...)
public record AccionSugerida(String codigo, String etiqueta, Map<String, Object> datos) {

    public static AccionSugerida de(String codigo, String etiqueta) {
        return new AccionSugerida(codigo, etiqueta, Map.of());
    }

    public static AccionSugerida de(String codigo, String etiqueta, String clave, Object valor) {
        return new AccionSugerida(codigo, etiqueta, Map.of(clave, valor));
    }
}
