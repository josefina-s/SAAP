package com.saap.estudio.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// interrumpida=true corta la sesion antes de terminar (CU-07 E1).
// En modo POMODORO se informan los minutos de concentracion y de descanso
// configurados (si faltan, se usan 25 y 5): los descansos no cuentan como estudio.
public record FinalizarSesionRequest(
    Boolean interrumpida,
    @Min(value = 1, message = "El bloque de concentracion debe durar entre 1 y 180 minutos")
    @Max(value = 180, message = "El bloque de concentracion debe durar entre 1 y 180 minutos")
    Integer pomodoroTrabajoMinutos,
    @Min(value = 1, message = "El descanso debe durar entre 1 y 60 minutos")
    @Max(value = 60, message = "El descanso debe durar entre 1 y 60 minutos")
    Integer pomodoroDescansoMinutos
) {
}
