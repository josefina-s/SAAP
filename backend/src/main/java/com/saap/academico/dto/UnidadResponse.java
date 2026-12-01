package com.saap.academico.dto;

import java.math.BigDecimal;

public record UnidadResponse(Integer id, String nombre, Short orden, Short progreso, BigDecimal horasEstimadas) {

    public static UnidadResponse de(com.saap.academico.model.Unidad unidad) {
        return new UnidadResponse(unidad.getId(), unidad.getNombre(), unidad.getOrden(), unidad.getProgreso(), unidad.getHorasEstimadas());
    }
}
