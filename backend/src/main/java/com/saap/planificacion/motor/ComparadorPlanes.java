package com.saap.planificacion.motor;

import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;

import java.util.ArrayList;
import java.util.List;

// Compara el plan anterior con el nuevo (CU-04 paso 4). Una sesion se
// considera "la misma" si coincide la tarea (materia, unidad, evaluacion, tipo) y
// el horario; la prioridad no cuenta, porque cambia sola con el paso del tiempo.
public final class ComparadorPlanes {

    private ComparadorPlanes() {
    }

    // agregadas: estan en el plan nuevo y no estaban. eliminadas: estaban y ya
    // no estan. sinCambios: cuantas sesiones se mantienen igual.
    public record Comparacion(List<SesionPlanificada> agregadas, List<SesionPlanificada> eliminadas, int sinCambios) {
    }

    public static Comparacion comparar(List<SesionPlanificada> anterior, List<SesionPlanificada> nuevo) {
        List<SesionPlanificada> agregadas = new ArrayList<>();
        List<SesionPlanificada> eliminadas = new ArrayList<>(anterior);
        int sinCambios = 0;

        for (SesionPlanificada sesion : nuevo) {
            SesionPlanificada igual = buscarIgual(eliminadas, sesion);
            if (igual != null) {
                eliminadas.remove(igual);
                sinCambios++;
            } else {
                agregadas.add(sesion);
            }
        }
        return new Comparacion(agregadas, eliminadas, sinCambios);
    }

    private static SesionPlanificada buscarIgual(List<SesionPlanificada> sesiones, SesionPlanificada buscada) {
        for (SesionPlanificada sesion : sesiones) {
            if (sesion.materiaId().equals(buscada.materiaId())
                    && java.util.Objects.equals(sesion.unidadId(), buscada.unidadId())
                    && java.util.Objects.equals(sesion.evaluacionId(), buscada.evaluacionId())
                    && sesion.tipo() == buscada.tipo()
                    && sesion.inicio().equals(buscada.inicio())
                    && sesion.fin().equals(buscada.fin())) {
                return sesion;
            }
        }
        return null;
    }
}
