package com.saap.planificacion.config;

import com.saap.planificacion.automatica.DetectorDesvio.Parametros;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

// Parametros de la replanificacion automatica (Fase B), leidos de application.yml (seccion
// saap.replanificacion-automatica). El significado de cada uno esta en DetectorDesvio.
//   habilitada: interruptor general. Apagada, no corre el scheduler ni se evalua el desvio al abrir la
//   app, y tampoco se marcan NO_CUMPLIDA las vencidas ni se finalizan los planes (eso lo hace el barrido).
@ConfigurationProperties(prefix = "saap.replanificacion-automatica")
public record ReplanificacionAutomaticaProperties(
        @DefaultValue("true") boolean habilitada,
        @DefaultValue("3") int ventanaDias,
        @DefaultValue("0.30") double umbralIncumplimiento,
        @DefaultValue("2") int minimoActividades,
        @DefaultValue("60") int minimoMinutos,
        @DefaultValue("1") int maxPorDia) {

    public Parametros aParametros() {
        return new Parametros(ventanaDias, umbralIncumplimiento, minimoActividades, minimoMinutos, maxPorDia);
    }
}
