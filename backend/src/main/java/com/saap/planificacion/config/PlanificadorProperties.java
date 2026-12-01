package com.saap.planificacion.config;

import com.saap.planificacion.motor.ConfiguracionMotor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// Parametros del motor de planificacion, leidos de application.yml (seccion
// saap.planificador). Los valores por defecto son los del diseno; el significado
// de cada uno esta en ConfiguracionMotor.
@ConfigurationProperties(prefix = "saap.planificador")
public record PlanificadorProperties(
        @DefaultValue("6") double horasBaseUnidad,
        @DefaultValue("0.8") double factorDificultadMin,
        @DefaultValue("1.4") double factorDificultadMax,
        @DefaultValue("2") int repasoFinalDias,
        @DefaultValue("0.2") double repasoProporcion,
        @DefaultValue("3") int maxMateriasPorDia,
        @DefaultValue("30") int sesionMinimaMin,
        @DefaultValue("120") int sesionMaximaMin,
        @DefaultValue("0.85") double umbralAjustado,
        @DefaultValue("2") int sesionesSemanaMin,
        @DefaultValue("3") int sesionesSemanaMax,
        @DefaultValue("3") int repasoUnidadDias1,
        @DefaultValue("10") int repasoUnidadDias2,
        @DefaultValue("20") int repasoMinMinutos,
        @DefaultValue("30") int repasoMaxMinutos,
        @DefaultValue("28") int periodoAprendizajeDias,
        @DefaultValue("120") int horizonteMaxDias,
        @DefaultValue("2") int congelamientoHoras,
        @DefaultValue("240") int cumplidoMaxSesionMin) {

    public ConfiguracionMotor aConfiguracion() {
        return new ConfiguracionMotor(horasBaseUnidad, factorDificultadMin, factorDificultadMax, repasoFinalDias,
                repasoProporcion, maxMateriasPorDia, sesionMinimaMin, sesionMaximaMin, umbralAjustado,
                sesionesSemanaMin, sesionesSemanaMax, repasoUnidadDias1, repasoUnidadDias2, repasoMinMinutos,
                repasoMaxMinutos, periodoAprendizajeDias, horizonteMaxDias, congelamientoHoras, cumplidoMaxSesionMin);
    }
}
