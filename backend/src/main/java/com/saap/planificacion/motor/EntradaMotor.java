package com.saap.planificacion.motor;

import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

// Todo lo que el motor necesita saber, en objetos simples. El servicio
// (que si conoce la base de datos) arma esta entrada a partir de las
// entidades; asi el motor no depende de JPA ni de Spring y se prueba solo.
//
// Las horas son horas locales del estudiante (America/Argentina/Buenos_Aires).
//
// fechaInicio: desde cuando planificar (null = desde ahora).
// fechaFin: hasta cuando (solo la usa el plan por aprendizaje; null = hasta donde alcance).
// minutosDiariosMax / minutosSemanalesMax: topes pedidos por el estudiante (null = sin tope).
// congelamientoMinutos / sesionesFijas: solo al replanificar. Las sesiones fijas son las que ya
// empezaron o empiezan dentro de la ventana de congelamiento: no se mueven, ocupan su hueco y sus
// minutos se descuentan del trabajo pendiente. El resto se planifica desde ahora + congelamiento.
// Al generar un plan son 0 y lista vacia.
public record EntradaMotor(
        LocalDateTime ahora,
        TipoPlan tipo,
        LocalDate fechaInicio,
        LocalDate fechaFin,
        Integer minutosDiariosMax,
        Integer minutosSemanalesMax,
        List<MateriaEntrada> materias,
        List<BloqueEntrada> bloques,
        int congelamientoMinutos,
        List<SesionPlanificada> sesionesFijas) {

    // Sin sesiones fijas ni ventana de congelamiento (generar un plan).
    public EntradaMotor(
            LocalDateTime ahora, TipoPlan tipo, LocalDate fechaInicio, LocalDate fechaFin,
            Integer minutosDiariosMax, Integer minutosSemanalesMax,
            List<MateriaEntrada> materias, List<BloqueEntrada> bloques) {
        this(ahora, tipo, fechaInicio, fechaFin, minutosDiariosMax, minutosSemanalesMax, materias, bloques, 0, List.of());
    }

    // Sin fechas ni topes: planificar desde ahora con todo el tiempo disponible.
    public EntradaMotor(LocalDateTime ahora, TipoPlan tipo, List<MateriaEntrada> materias, List<BloqueEntrada> bloques) {
        this(ahora, tipo, null, null, null, null, materias, bloques);
    }

    // Materia incluida en el plan (el servicio ya filtro las unidades elegidas).
    // Solo se pasan las evaluaciones que todavia no se rindieron.
    // evaluacionObjetivoId: la evaluacion elegida para el plan por examen
    // (null = la proxima evaluacion futura de la materia).
    public record MateriaEntrada(
            Integer id,
            String nombre,
            Integer dificultad,
            List<UnidadEntrada> unidades,
            List<EvaluacionEntrada> evaluaciones,
            Integer evaluacionObjetivoId) {

        public MateriaEntrada(Integer id, String nombre, Integer dificultad,
                              List<UnidadEntrada> unidades, List<EvaluacionEntrada> evaluaciones) {
            this(id, nombre, dificultad, unidades, evaluaciones, null);
        }
    }

    // progreso: 0 a 100. minutosReales: lo ya estudiado de esta unidad segun las sesiones
    // reales del estudiante (el servicio los suma; no dependen del plan).
    // horasEstimadas: lo que cargo el estudiante (null = usar las horas base).
    // ultimoEstudio: cuando termino el ultimo estudio real de la unidad (null = nunca se estudio) y
    // repasosHechos: cuantos repasos de la unidad ya se cumplieron. Solo los usa el plan por
    // aprendizaje, para seguir agendando los repasos de una unidad que ya se estudio.
    public record UnidadEntrada(Integer id, String nombre, int progreso, int minutosReales, Double horasEstimadas,
                                LocalDateTime ultimoEstudio, int repasosHechos) {

        public UnidadEntrada(Integer id, String nombre, int progreso, int minutosReales, Double horasEstimadas) {
            this(id, nombre, progreso, minutosReales, horasEstimadas, null, 0);
        }

        public UnidadEntrada(Integer id, String nombre, int progreso, int minutosReales) {
            this(id, nombre, progreso, minutosReales, null);
        }
    }

    public record EvaluacionEntrada(Integer id, String titulo, LocalDate fecha, Integer peso) {
    }

    // Igual que bloque_disponibilidad: recurrente usa diaSemana (1=lunes..7=domingo),
    // la excepcion puntual usa fecha. esDisponible=false bloquea tiempo.
    public record BloqueEntrada(
            boolean recurrente,
            Integer diaSemana,
            LocalDate fecha,
            LocalTime horaInicio,
            LocalTime horaFin,
            boolean esDisponible) {
    }
}
