package com.saap.planificacion.automatica;

import com.saap.planificacion.model.EstadoActividad;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// Detector de desvio. Decide si el plan se desvio lo
// suficiente como para replanificarlo solo. Es calculo puro y determinista: no usa Spring, ni la
// base de datos, ni IA, ni el reloj ("hoy" entra como dato), asi que se prueba con fechas fijas.
//
// Regla:
//  - Ventana: las actividades que terminan despues de la referencia (la ultima replanificacion o,
//    si no hubo, la creacion del plan) y dentro de los N dias cerrados anteriores a hoy. Las faltas
//    que ya se atendieron en una replanificacion quedan antes de la referencia y no vuelven a contar.
//  - Las REPROGRAMADA no cuentan (ni como planificadas ni como incumplidas): ya se movieron.
//  - Dispara si en la ventana hay al menos "minimoActividades" actividades o "minimoMinutos" minutos
//    planificados Y los minutos incumplidos (NO_CUMPLIDA y PENDIENTE vencida) son el umbral o mas.
//  - A lo sumo "maxPorDia" replanificaciones automaticas por dia.
// El detector solo devuelve NADA o REPLANIFICAR. AVISAR_SOBRECARGA lo asigna el servicio cuando, al
// calcular la propuesta, esta resulta tener sobrecarga (eso no se sabe sin correr el motor).
public final class DetectorDesvio {

    public enum Accion {
        NADA,
        REPLANIFICAR,
        AVISAR_SOBRECARGA
    }

    // Una actividad del plan, ya convertida a hora local (Buenos Aires): estado, cuando termina y cuanto dura.
    public record ActividadDelPlan(EstadoActividad estado, LocalDateTime fin, int minutos) {
    }

    public record Parametros(int ventanaDias, double umbralIncumplimiento, int minimoActividades, int minimoMinutos, int maxPorDia) {
    }

    // La decision y las metricas que la justifican (para el historial y para el mensaje de la alerta).
    public record Decision(Accion accion, int actividadesPlanificadas, int actividadesIncumplidas,
                           int minutosPlanificados, int minutosIncumplidos, double proporcion, String razon) {
    }

    public Decision decidir(List<ActividadDelPlan> actividades, LocalDateTime referencia, LocalDate hoy,
                            Parametros parametros, int automaticasHoy) {
        LocalDate primerDia = hoy.minusDays(parametros.ventanaDias());
        int planificadas = 0;
        int incumplidas = 0;
        int minutosPlanificados = 0;
        int minutosIncumplidos = 0;
        for (ActividadDelPlan actividad : actividades) {
            LocalDate dia = actividad.fin().toLocalDate();
            boolean enLaVentana = actividad.fin().isAfter(referencia) && !dia.isBefore(primerDia) && dia.isBefore(hoy);
            if (!enLaVentana || actividad.estado() == EstadoActividad.REPROGRAMADA) {
                continue;
            }
            planificadas++;
            minutosPlanificados += actividad.minutos();
            // En la ventana todo es de un dia cerrado: una PENDIENTE ya esta vencida.
            if (actividad.estado() == EstadoActividad.NO_CUMPLIDA || actividad.estado() == EstadoActividad.PENDIENTE) {
                incumplidas++;
                minutosIncumplidos += actividad.minutos();
            }
        }
        double proporcion = minutosPlanificados == 0 ? 0 : (double) minutosIncumplidos / minutosPlanificados;

        if (automaticasHoy >= parametros.maxPorDia()) {
            return decision(Accion.NADA, planificadas, incumplidas, minutosPlanificados, minutosIncumplidos, proporcion,
                "Ya hubo una replanificación automática hoy.");
        }
        boolean suficientesDatos = planificadas >= parametros.minimoActividades() || minutosPlanificados >= parametros.minimoMinutos();
        if (!suficientesDatos) {
            return decision(Accion.NADA, planificadas, incumplidas, minutosPlanificados, minutosIncumplidos, proporcion,
                "Hay pocas actividades planificadas en los últimos días para evaluar un desvío.");
        }
        // Pequena tolerancia para que 30 de 100 minutos (0,3) alcance el umbral de 0,30 sin errores de redondeo.
        if (proporcion + 1e-9 < parametros.umbralIncumplimiento()) {
            return decision(Accion.NADA, planificadas, incumplidas, minutosPlanificados, minutosIncumplidos, proporcion,
                "El incumplimiento reciente no llega al umbral.");
        }
        String razon = "no se cumplieron " + incumplidas + " de " + planificadas + " actividades de los últimos "
            + parametros.ventanaDias() + " días (" + minutosIncumplidos + " de " + minutosPlanificados + " minutos, el "
            + Math.round(proporcion * 100) + " %)";
        return decision(Accion.REPLANIFICAR, planificadas, incumplidas, minutosPlanificados, minutosIncumplidos, proporcion, razon);
    }

    private Decision decision(Accion accion, int planificadas, int incumplidas, int minutosPlanificados,
                              int minutosIncumplidos, double proporcion, String razon) {
        return new Decision(accion, planificadas, incumplidas, minutosPlanificados, minutosIncumplidos, proporcion, razon);
    }
}
