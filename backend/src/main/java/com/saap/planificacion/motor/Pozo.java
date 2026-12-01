package com.saap.planificacion.motor;

// Trabajo pendiente de una unidad, en minutos. Va bajando a medida que se le asignan sesiones.
class Pozo {
    final Integer unidadId;
    final TipoActividad tipo;
    int minutos;

    Pozo(Integer unidadId, int minutos) {
        this(unidadId, minutos, TipoActividad.ESTUDIO);
    }

    Pozo(Integer unidadId, int minutos, TipoActividad tipo) {
        this.unidadId = unidadId;
        this.minutos = minutos;
        this.tipo = tipo;
    }
}
