package com.saap.planificacion.motor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// Lo que devuelve el motor: las sesiones propuestas, el informe de viabilidad de
// cada evaluacion (CU-03 excepcion E1), lo que quedo afuera del plan (avisos) y,
// en el plan por aprendizaje, las metas de cada semana.
public record ResultadoMotor(
        LocalDate fechaInicio,
        LocalDate fechaFin,
        List<SesionPlanificada> sesiones,
        List<Sobrecarga> sobrecargas,
        List<InformeObjetivo> informe,
        List<String> avisos,
        List<MetaSemanal> metasSemanales) {

    // Una sesion ubicada en un hueco concreto. prioridad va de 1 a 5 (5 = la mas
    // urgente e importante). tipo: ESTUDIO o REPASO. motivo: por que se puso ese dia.
    public record SesionPlanificada(
            Integer materiaId,
            Integer unidadId,
            Integer evaluacionId,
            LocalDateTime inicio,
            LocalDateTime fin,
            int prioridad,
            TipoActividad tipo,
            String motivo) {

        // Sesion de estudio sin motivo.
        public SesionPlanificada(Integer materiaId, Integer unidadId, Integer evaluacionId,
                                 LocalDateTime inicio, LocalDateTime fin, int prioridad) {
            this(materiaId, unidadId, evaluacionId, inicio, fin, prioridad, TipoActividad.ESTUDIO, null);
        }
    }

    // Minutos que faltan para llegar a una evaluacion con lo que hay disponible.
    public record Sobrecarga(Integer evaluacionId, String titulo, int faltanteMinutos) {
    }

    // OK: sobra tiempo. AJUSTADO: hay que usar mas del 85 % del tiempo disponible.
    // SOBRECARGA: no alcanza el tiempo.
    public enum EstadoViabilidad {
        OK,
        AJUSTADO,
        SOBRECARGA
    }

    // Viabilidad de preparar una evaluacion. minutosDisponibles es el tiempo libre
    // hasta su fecha, descontado lo que necesitan las evaluaciones anteriores.
    public record InformeObjetivo(
            Integer materiaId,
            String materiaNombre,
            Integer evaluacionId,
            String evaluacionTitulo,
            LocalDate fechaEvaluacion,
            int minutosNecesarios,
            int minutosDisponibles,
            int faltanteMinutos,
            EstadoViabilidad estado) {
    }

    // Meta de una semana (plan por aprendizaje): cuanto estudiar de una materia
    // y que unidades avanzar. semana es el lunes de esa semana.
    public record MetaSemanal(LocalDate semana, Integer materiaId, int minutos, List<Integer> unidadIds) {
    }

    public boolean haySobrecarga() {
        return !sobrecargas.isEmpty();
    }

    public int totalMinutos() {
        return sesiones.stream()
                .mapToInt(s -> (int) new Intervalo(s.inicio(), s.fin()).minutos())
                .sum();
    }
}
