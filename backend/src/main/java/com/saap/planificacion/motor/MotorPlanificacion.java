package com.saap.planificacion.motor;

import java.time.LocalDate;
import java.time.LocalDateTime;

// Motor de planificacion (CU-03 y CU-04). Es una clase pura: no usa Spring
// ni la base de datos, solo recibe una EntradaMotor y devuelve un
// ResultadoMotor. Por eso se prueba con tests unitarios simples y es
// determinista: la misma entrada da siempre el mismo plan (no hay azar ni IA).
//
// Este objeto solo elige el algoritmo segun el tipo de plan:
//   POR_EXAMEN  -> PlanificadorPorExamen
//   APRENDIZAJE -> PlanificadorAprendizaje
//
// Para replanificar (CU-04) se vuelve a llamar con "ahora" actualizado, la
// disponibilidad nueva y los minutos ya cumplidos de cada unidad.
public class MotorPlanificacion {

    private final PlanificadorPorExamen porExamen;
    private final PlanificadorAprendizaje aprendizaje;

    public MotorPlanificacion(ConfiguracionMotor config) {
        this.porExamen = new PlanificadorPorExamen(config);
        this.aprendizaje = new PlanificadorAprendizaje(config);
    }

    public MotorPlanificacion() {
        this(ConfiguracionMotor.porDefecto());
    }

    public ResultadoMotor planificar(EntradaMotor entrada) {
        LocalDateTime inicio = inicioDelPlan(entrada);
        return entrada.tipo() == TipoPlan.APRENDIZAJE
                ? aprendizaje.planificar(entrada, inicio)
                : porExamen.planificar(entrada, inicio);
    }

    // El plan arranca ahora (o en la fecha de inicio pedida, si es posterior). Al replanificar,
    // arranca despues de la ventana de congelamiento: ahora + congelamiento, redondeado.
    // Excepcion: si ese corrimiento pasa del ultimo dia de estudio (el dia anterior a la evaluacion mas
    // cercana en un plan por examen, o la fecha de fin en un plan por aprendizaje), el plan arranca
    // en "ahora" redondeado. Las sesiones congeladas siguen ocupando su hueco, pero en ese caso borde
    // puede aparecer una sesion nueva dentro de la ventana de congelamiento.
    private LocalDateTime inicioDelPlan(EntradaMotor entrada) {
        LocalDateTime inicio = redondearArriba(entrada.ahora().plusMinutes(entrada.congelamientoMinutos()));
        LocalDate ultimoDia = ultimoDiaDeEstudio(entrada);
        if (ultimoDia != null && inicio.toLocalDate().isAfter(ultimoDia)) {
            inicio = redondearArriba(entrada.ahora());
        }
        if (entrada.fechaInicio() != null && entrada.fechaInicio().isAfter(inicio.toLocalDate())) {
            inicio = entrada.fechaInicio().atStartOfDay();
        }
        return inicio;
    }

    // Ultimo dia en que se puede estudiar, o null si no hay un limite claro.
    private LocalDate ultimoDiaDeEstudio(EntradaMotor entrada) {
        if (entrada.tipo() == TipoPlan.APRENDIZAJE) {
            return entrada.fechaFin();
        }
        LocalDate hoy = entrada.ahora().toLocalDate();
        LocalDate masCercana = null;
        for (EntradaMotor.MateriaEntrada materia : entrada.materias()) {
            for (EntradaMotor.EvaluacionEntrada evaluacion : materia.evaluaciones()) {
                boolean esLaElegida = materia.evaluacionObjetivoId() == null || materia.evaluacionObjetivoId().equals(evaluacion.id());
                if (esLaElegida && evaluacion.fecha().isAfter(hoy) && (masCercana == null || evaluacion.fecha().isBefore(masCercana))) {
                    masCercana = evaluacion.fecha();
                }
            }
        }
        return masCercana == null ? null : masCercana.minusDays(1);
    }

    // Las sesiones arrancan en un multiplo de 15 minutos (09:07 -> 09:15).
    private LocalDateTime redondearArriba(LocalDateTime momento) {
        LocalDateTime sinSegundos = momento.withSecond(0).withNano(0);
        int resto = sinSegundos.getMinute() % 15;
        boolean teniaSegundos = momento.getSecond() != 0 || momento.getNano() != 0;
        if (resto == 0 && !teniaSegundos) {
            return sinSegundos;
        }
        return sinSegundos.plusMinutes(15 - resto);
    }
}
