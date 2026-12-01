package com.saap.agente.dto;

import com.saap.agente.model.Alerta;
import com.saap.common.util.ZonaHoraria;

import java.time.LocalDateTime;

// Una alerta del agente de seguimiento (hora de Buenos Aires).
public record AlertaResponse(
    Integer id,
    Integer planId,
    LocalDateTime fecha,
    String mensaje,
    String sugerencia,
    boolean generadaConIa,
    boolean leida
) {

    public static AlertaResponse de(Alerta alerta) {
        return new AlertaResponse(
            alerta.getId(), alerta.getPlanId(), ZonaHoraria.aLocal(alerta.getFecha()),
            alerta.getMensaje(), alerta.getSugerencia(), alerta.isGeneradaConIa(), alerta.isLeida()
        );
    }
}
