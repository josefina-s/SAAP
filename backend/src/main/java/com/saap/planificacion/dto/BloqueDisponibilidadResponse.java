package com.saap.planificacion.dto;

import com.saap.planificacion.model.BloqueDisponibilidad;

import java.time.LocalDate;
import java.time.LocalTime;

// "aviso" es opcional: solo lo trae la respuesta de agregar una excepcion, cuando el horario cargado
// no se va a poder usar (por ejemplo, un tiempo extra que cae dentro de la ventana de congelamiento).
public record BloqueDisponibilidadResponse(
    Integer id,
    boolean recurrente,
    Short diaSemana,
    LocalDate fecha,
    LocalTime horaInicio,
    LocalTime horaFin,
    boolean esDisponible,
    String aviso
) {

    public static BloqueDisponibilidadResponse de(BloqueDisponibilidad bloque) {
        return new BloqueDisponibilidadResponse(
            bloque.getId(),
            bloque.isRecurrente(),
            bloque.getDiaSemana(),
            bloque.getFecha(),
            bloque.getHoraInicio(),
            bloque.getHoraFin(),
            bloque.isEsDisponible(),
            null
        );
    }

    public BloqueDisponibilidadResponse conAviso(String aviso) {
        return new BloqueDisponibilidadResponse(id, recurrente, diaSemana, fecha, horaInicio, horaFin, esDisponible, aviso);
    }
}
