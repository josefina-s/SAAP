package com.saap.planificacion.progreso;

import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.motor.TipoActividad;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

// Calculo del progreso de un plan (Fase C). Clase pura: no usa Spring, ni base de datos, ni el reloj.
// "Ahora" entra como dato y todas las horas son locales (Buenos Aires), asi que se prueba con numeros.
//
// Regla central: se compara lo planificado contra lo realizado hasta ahora.
//  - Entra en la comparacion una actividad que ya termino (fecha_fin <= ahora) o que esta CUMPLIDA
//    aunque su horario no haya vencido (estudiar "ahora" una actividad del dia se ve enseguida). Las
//    REPROGRAMADA no entran nunca (ya no estaban planificadas para ese horario) y las PENDIENTE que
//    todavia no vencieron tampoco.
//  - Planificado: minutos de las actividades que entran. Realizado: minutos de las sesiones de estudio
//    vinculadas a esas actividades.
//  - Cada sesion cae en un solo lugar y ninguna se pierde: o es "realizado" de una actividad que entra
//    en la comparacion, o es "estudio fuera del plan" (sin actividad, de una actividad de otro plan, de
//    una REPROGRAMADA o de una PENDIENTE que todavia no vencio).
public final class CalculadorProgreso {

    private CalculadorProgreso() {
    }

    // ---- Entradas ----

    // Umbrales del estado general (proporciones de 0 a 1) y cuantas actividades recientes se devuelven.
    public record Parametros(double umbralAlDia, double umbralAlgoAtrasado, int actividadesRecientes) {
    }

    public record Actividad(Integer id, Integer materiaId, String unidadNombre, TipoActividad tipo, EstadoActividad estado,
                            LocalDateTime inicio, LocalDateTime fin, LocalDateTime fechaEstado, Integer replanificacionId) {
        int minutos() {
            return (int) Duration.between(inicio, fin).toMinutes();
        }
    }

    // Una sesion de estudio cerrada, con los minutos ya limitados por el tope por sesion.
    // actividadId es null si la sesion no esta vinculada a ninguna actividad.
    public record Sesion(Integer actividadId, int minutos) {
    }

    public record MateriaDato(Integer id, String nombre, List<Integer> progresoUnidades, List<LocalDate> evaluaciones) {
    }

    // ---- Salidas ----

    public record EstadoGeneral(Nivel nivel, Integer porcentaje, int minutosPlanificados, int minutosRealizados) {
        public enum Nivel {
            AL_DIA,
            ALGO_ATRASADO,
            ATRASADO,
            SIN_VENCIDAS
        }
    }

    public record Contador(int estudio, int repaso) {
    }

    public record Contadores(Contador cumplidas, Contador noCumplidas, Contador reprogramadas, Contador pendientes) {
    }

    public record ProgresoMateria(Integer materiaId, String materiaNombre, int minutosPlanificados, int minutosRealizados,
                                  Integer porcentaje, Integer progresoUnidades, LocalDate proximaEvaluacion,
                                  Integer diasParaEvaluacion) {
    }

    public record SemanaProgreso(LocalDate semana, int minutosPlanificados, int minutosRealizados) {
    }

    public record ActividadReciente(Integer id, Integer materiaId, String materiaNombre, String unidadNombre, TipoActividad tipo,
                                    EstadoActividad estado, LocalDateTime inicio, LocalDateTime fin, LocalDateTime fechaEstado,
                                    Integer replanificacionId) {
    }

    public record Resultado(EstadoGeneral general, Contadores contadores, List<ProgresoMateria> materias,
                            List<SemanaProgreso> semanas, List<ActividadReciente> recientes, int estudioFueraDelPlanMinutos) {
    }

    // ---- Calculo ----

    public static Resultado calcular(LocalDateTime ahora, Parametros parametros, List<Actividad> actividades,
                                     List<Sesion> sesiones, List<MateriaDato> materias) {
        // Actividades que entran en la comparacion (ver la regla central arriba).
        Set<Integer> enBase = new HashSet<>();
        for (Actividad a : actividades) {
            boolean entra = a.estado() == EstadoActividad.CUMPLIDA
                || (a.estado() != EstadoActividad.REPROGRAMADA && !a.fin().isAfter(ahora));
            if (entra) {
                enBase.add(a.id());
            }
        }

        // Cada sesion va a un solo lugar.
        Map<Integer, Integer> realizadoPorActividad = new HashMap<>();
        int fueraDelPlan = 0;
        for (Sesion sesion : sesiones) {
            if (sesion.actividadId() != null && enBase.contains(sesion.actividadId())) {
                realizadoPorActividad.merge(sesion.actividadId(), sesion.minutos(), Integer::sum);
            } else {
                fueraDelPlan += sesion.minutos();
            }
        }

        int planificado = 0;
        int realizado = 0;
        Map<Integer, int[]> porMateria = new HashMap<>(); // materiaId -> {planificado, realizado}
        TreeMap<LocalDate, int[]> porSemana = new TreeMap<>();
        for (Actividad a : actividades) {
            if (!enBase.contains(a.id())) {
                continue;
            }
            int minutos = a.minutos();
            int real = realizadoPorActividad.getOrDefault(a.id(), 0);
            planificado += minutos;
            realizado += real;
            int[] materia = porMateria.computeIfAbsent(a.materiaId(), id -> new int[2]);
            materia[0] += minutos;
            materia[1] += real;
            int[] semana = porSemana.computeIfAbsent(lunesDe(a.inicio().toLocalDate()), s -> new int[2]);
            semana[0] += minutos;
            semana[1] += real;
        }

        return new Resultado(
            estadoGeneral(parametros, planificado, realizado),
            contadores(actividades),
            progresoPorMateria(ahora.toLocalDate(), actividades, materias, porMateria),
            serieSemanal(porSemana),
            recientes(parametros, actividades, materias),
            fueraDelPlan);
    }

    private static EstadoGeneral estadoGeneral(Parametros parametros, int planificado, int realizado) {
        if (planificado == 0) {
            return new EstadoGeneral(EstadoGeneral.Nivel.SIN_VENCIDAS, null, 0, realizado);
        }
        double proporcion = (double) realizado / planificado;
        EstadoGeneral.Nivel nivel;
        // La tolerancia evita que 0,9 calculado con decimales quede apenas por debajo del umbral.
        if (proporcion + 1e-9 >= parametros.umbralAlDia()) {
            nivel = EstadoGeneral.Nivel.AL_DIA;
        } else if (proporcion + 1e-9 >= parametros.umbralAlgoAtrasado()) {
            nivel = EstadoGeneral.Nivel.ALGO_ATRASADO;
        } else {
            nivel = EstadoGeneral.Nivel.ATRASADO;
        }
        return new EstadoGeneral(nivel, porcentaje(realizado, planificado), planificado, realizado);
    }

    private static Contadores contadores(List<Actividad> actividades) {
        return new Contadores(
            contar(actividades, EstadoActividad.CUMPLIDA),
            contar(actividades, EstadoActividad.NO_CUMPLIDA),
            contar(actividades, EstadoActividad.REPROGRAMADA),
            contar(actividades, EstadoActividad.PENDIENTE));
    }

    private static Contador contar(List<Actividad> actividades, EstadoActividad estado) {
        int estudio = 0;
        int repaso = 0;
        for (Actividad a : actividades) {
            if (a.estado() == estado) {
                if (a.tipo() == TipoActividad.REPASO) {
                    repaso++;
                } else {
                    estudio++;
                }
            }
        }
        return new Contador(estudio, repaso);
    }

    // Una fila por materia que tiene actividades en el plan, ordenada por nombre.
    private static List<ProgresoMateria> progresoPorMateria(LocalDate hoy, List<Actividad> actividades, List<MateriaDato> materias,
                                                            Map<Integer, int[]> minutos) {
        Set<Integer> conActividades = new HashSet<>();
        actividades.forEach(a -> conActividades.add(a.materiaId()));
        List<ProgresoMateria> filas = new ArrayList<>();
        for (MateriaDato materia : materias) {
            if (!conActividades.contains(materia.id())) {
                continue;
            }
            int[] m = minutos.getOrDefault(materia.id(), new int[2]);
            Integer progreso = materia.progresoUnidades().isEmpty() ? null
                : (int) Math.round(materia.progresoUnidades().stream().mapToInt(Integer::intValue).average().orElse(0));
            LocalDate proxima = materia.evaluaciones().stream().filter(f -> !f.isBefore(hoy)).min(Comparator.naturalOrder()).orElse(null);
            Integer dias = proxima == null ? null : (int) ChronoUnit.DAYS.between(hoy, proxima);
            filas.add(new ProgresoMateria(materia.id(), materia.nombre(), m[0], m[1],
                m[0] == 0 ? null : porcentaje(m[1], m[0]), progreso, proxima, dias));
        }
        filas.sort(Comparator.comparing(ProgresoMateria::materiaNombre));
        return filas;
    }

    // De la primera a la ultima semana con actividades, sin saltear ninguna (las vacias van en cero).
    private static List<SemanaProgreso> serieSemanal(TreeMap<LocalDate, int[]> porSemana) {
        List<SemanaProgreso> serie = new ArrayList<>();
        if (porSemana.isEmpty()) {
            return serie;
        }
        for (LocalDate lunes = porSemana.firstKey(); !lunes.isAfter(porSemana.lastKey()); lunes = lunes.plusWeeks(1)) {
            int[] m = porSemana.getOrDefault(lunes, new int[2]);
            serie.add(new SemanaProgreso(lunes, m[0], m[1]));
        }
        return serie;
    }

    // Las ultimas actividades CUMPLIDA o NO_CUMPLIDA, por fecha de estado. Las REPROGRAMADA no van: ya estan
    // resumidas en el historial de replanificaciones (y una replanificacion deja varias juntas).
    private static List<ActividadReciente> recientes(Parametros parametros, List<Actividad> actividades, List<MateriaDato> materias) {
        Map<Integer, String> nombres = new HashMap<>();
        materias.forEach(m -> nombres.put(m.id(), m.nombre()));
        return actividades.stream()
            .filter(a -> a.estado() == EstadoActividad.CUMPLIDA || a.estado() == EstadoActividad.NO_CUMPLIDA)
            .filter(a -> a.fechaEstado() != null)
            .sorted(Comparator.comparing(Actividad::fechaEstado).reversed().thenComparing(Actividad::id, Comparator.reverseOrder()))
            .limit(parametros.actividadesRecientes())
            .map(a -> new ActividadReciente(a.id(), a.materiaId(), nombres.get(a.materiaId()), a.unidadNombre(), a.tipo(),
                a.estado(), a.inicio(), a.fin(), a.fechaEstado(), a.replanificacionId()))
            .toList();
    }

    private static int porcentaje(int parte, int total) {
        return (int) Math.round(parte * 100.0 / total);
    }

    private static LocalDate lunesDe(LocalDate fecha) {
        return fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
