package com.saap.planificacion.config;

import com.saap.planificacion.progreso.CalculadorProgreso.Parametros;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// Parametros de la pantalla "Progreso del plan" (Fase C), leidos de application.yml (seccion saap.progreso).
//   umbralAlDia: desde esta proporcion de lo planificado hasta hoy el estado es "Al dia".
//   umbralAlgoAtrasado: desde esta y hasta el umbral anterior, "Algo atrasado"; por debajo, "Atrasado".
//   actividadesRecientes: cuantas actividades se muestran en "Actividad reciente".
@ConfigurationProperties(prefix = "saap.progreso")
public record ProgresoProperties(
        @DefaultValue("0.90") double umbralAlDia,
        @DefaultValue("0.70") double umbralAlgoAtrasado,
        @DefaultValue("10") int actividadesRecientes) {

    public Parametros aParametros() {
        return new Parametros(umbralAlDia, umbralAlgoAtrasado, actividadesRecientes);
    }
}
