package com.saap.planificacion.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Pedido para generar o confirmar un plan.
//  - tipo (POR_EXAMEN o APRENDIZAJE): obligatorio, rige para todo el plan.
//  - alcance AUTOMATICO (o sin alcance): entran todas las materias en curso.
//    PERSONALIZADO: entran solo las materias (y los temas de cada una) de "materias",
//    cada una con su evaluacion objetivo (en un plan por examen).
//  - fechaInicio: desde cuando planificar (sin dato: desde hoy).
//  - fechaFin: hasta cuando; solo se usa en el plan por aprendizaje.
//  - objetivoHorasDiarias / objetivoHorasSemanales: topes opcionales de estudio.
// Que cada dato este completo y sea valido lo controla PlanService.
public record PlanRequest(
    String tipo,
    String alcance,
    LocalDate fechaInicio,
    LocalDate fechaFin,
    @DecimalMin(value = "0.5", message = "El objetivo de horas diarias debe estar entre 0,5 y 24")
    @DecimalMax(value = "24", message = "El objetivo de horas diarias debe estar entre 0,5 y 24")
    BigDecimal objetivoHorasDiarias,
    @DecimalMin(value = "0.5", message = "El objetivo de horas semanales debe estar entre 0,5 y 168")
    @DecimalMax(value = "168", message = "El objetivo de horas semanales debe estar entre 0,5 y 168")
    BigDecimal objetivoHorasSemanales,
    @Valid List<SeleccionMateriaRequest> materias
) {

    // Plan sin fechas ni topes: es lo que usan el agente y los clientes anteriores.
    public PlanRequest(String tipo) {
        this(tipo, null, null, null, null, null, null);
    }

    public PlanRequest(String tipo, String alcance, List<SeleccionMateriaRequest> materias) {
        this(tipo, alcance, null, null, null, null, materias);
    }
}
