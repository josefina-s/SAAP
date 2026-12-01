package com.saap.academico.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

// CU-02 (cierre de materia, parte del recorrido de la Vision y Alcance):
// al cerrar una materia se registra la nota final y el estado queda en
// APROBADA o DESAPROBADA.
public record NotaFinalRequest(

    @NotNull(message = "La nota final es obligatoria")
    BigDecimal notaFinal,

    @NotBlank(message = "El estado final es obligatorio")
    String estado
) {
}
