package com.saap.planificacion.dto;

import java.time.LocalDateTime;

// Una actividad del plan, con los nombres ya resueltos para mostrarla. Las
// horas estan en hora de Buenos Aires. En una propuesta (todavia no guardada)
// id es null y estado es PENDIENTE.
// tipo: ESTUDIO o REPASO. motivo: por que se puso esa actividad ese dia (puede ser null).
// replanificacionId: id de la replanificacion en la que nacio la actividad (null si es del plan
// original o de una propuesta); sirve para marcarla como "Nueva".
public record ActividadResponse(
    Integer id,
    Integer materiaId,
    String materiaNombre,
    Integer unidadId,
    String unidadNombre,
    Integer evaluacionId,
    String evaluacionTitulo,
    LocalDateTime fechaInicio,
    LocalDateTime fechaFin,
    int prioridad,
    String estado,
    String tipo,
    String motivo,
    Integer replanificacionId
) {

    // Una actividad de estudio, sin motivo.
    public ActividadResponse(
        Integer id, Integer materiaId, String materiaNombre, Integer unidadId, String unidadNombre,
        Integer evaluacionId, String evaluacionTitulo, LocalDateTime fechaInicio, LocalDateTime fechaFin,
        int prioridad, String estado
    ) {
        this(id, materiaId, materiaNombre, unidadId, unidadNombre, evaluacionId, evaluacionTitulo,
            fechaInicio, fechaFin, prioridad, estado, "ESTUDIO", null, null);
    }
}
