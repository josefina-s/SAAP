package com.saap.estudio.model;

// Coincide con el CHECK de sesion_estudio.estado.
// INTERRUMPIDA: el estudiante corto antes de terminar (CU-07 excepcion E1);
// se guarda el tiempo parcial.
public enum EstadoSesion {
    EN_CURSO,
    FINALIZADA,
    INTERRUMPIDA
}
