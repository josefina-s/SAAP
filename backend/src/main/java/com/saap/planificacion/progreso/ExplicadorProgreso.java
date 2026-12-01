package com.saap.planificacion.progreso;

import com.saap.planificacion.progreso.CalculadorProgreso.EstadoGeneral.Nivel;
import com.saap.planificacion.progreso.CalculadorProgreso.ProgresoMateria;
import com.saap.planificacion.progreso.CalculadorProgreso.Resultado;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// Explica en palabras simples el estado general del plan ("Al dia", "Algo atrasado"...) y da un consejo.
// Son reglas fijas, sin IA: el mismo progreso da siempre el mismo texto, funciona aunque Kimi no este
// disponible y cada frase se puede explicar mirando la regla que la genera (decision del 2026-11-08).
// Clase pura: no usa Spring ni base de datos; se prueba con numeros.
//
// Dos textos:
//  - motivo: por que esta en ese estado (cuanto estudio frente a lo pedido y que materia pesa mas).
//  - consejo: que hacer, en este orden de prioridad:
//      1. si a alguna materia no le alcanza el tiempo libre (SOBRECARGA): ampliar la disponibilidad;
//      2. si una materia atrasada tiene una evaluacion cercana: priorizarla y decir si todavia llega;
//      3. si el tiempo viene justo (AJUSTADO): no faltar a las sesiones;
//      4. si no: hay tiempo de sobra, cumplir las proximas sesiones o registrar lo estudiado por fuera.
//    El consejo necesita la viabilidad, que solo existe para un plan vigente: sin ella (null) no se da consejo.
public final class ExplicadorProgreso {

    // Una evaluacion a esta cantidad de dias o menos se considera "cercana".
    static final int DIAS_EVALUACION_CERCANA = 7;

    private ExplicadorProgreso() {
    }

    // Lo que el explicador necesita del informe de viabilidad (minutos, para no trabajar con decimales).
    public record Viabilidad(Integer materiaId, String materiaNombre, String estado, int minutosNecesarios,
                             int minutosDisponibles, int minutosFaltantes) {
    }

    // consejo es null cuando el plan ya no esta vigente.
    public record Explicacion(String motivo, String consejo) {
    }

    public static Explicacion explicar(Resultado resultado, List<Viabilidad> viabilidad) {
        boolean vigente = viabilidad != null;
        Nivel nivel = resultado.general().nivel();
        return switch (nivel) {
            case SIN_VENCIDAS -> new Explicacion(
                "Todavía no venció ninguna actividad del plan, así que no hay con qué comparar.",
                vigente ? "Empezá con la primera sesión: a medida que estudies vas a ver acá cómo te va." : null);
            case AL_DIA -> alDia(resultado, vigente);
            case ALGO_ATRASADO, ATRASADO -> atrasado(resultado, viabilidad);
        };
    }

    private static Explicacion alDia(Resultado resultado, boolean vigente) {
        var general = resultado.general();
        String motivo = "Cumpliste el " + general.porcentaje() + " % de lo que el plan pedía hasta hoy ("
            + minutos(general.minutosRealizados()) + " de " + minutos(general.minutosPlanificados()) + ").";
        if (!vigente) {
            return new Explicacion(motivo, null);
        }
        Optional<ProgresoMateria> cercana = resultado.materias().stream()
            .filter(ExplicadorProgreso::tieneEvaluacionCercana)
            .min(Comparator.comparing(ProgresoMateria::diasParaEvaluacion));
        String consejo = cercana
            .map(m -> "Seguí así. " + m.materiaNombre() + " tiene una evaluación " + cuando(m.diasParaEvaluacion())
                + ": mantené el ritmo hasta entonces.")
            .orElse("Seguí así: cumplir las sesiones de cada día es lo que mantiene el plan al día.");
        return new Explicacion(motivo, consejo);
    }

    private static Explicacion atrasado(Resultado resultado, List<Viabilidad> viabilidad) {
        var general = resultado.general();
        StringBuilder motivo = new StringBuilder("Hasta hoy el plan pedía ").append(minutos(general.minutosPlanificados()))
            .append(" de estudio y registraste ").append(minutos(general.minutosRealizados())).append(".");
        resultado.materias().stream()
            .filter(m -> faltante(m) > 0)
            .max(Comparator.comparing(ExplicadorProgreso::faltante))
            .ifPresent(m -> motivo.append(" Lo que más te falta es ").append(m.materiaNombre())
                .append(" (").append(minutos(faltante(m))).append(" menos de lo pedido)."));
        int noCumplidas = resultado.contadores().noCumplidas().estudio() + resultado.contadores().noCumplidas().repaso();
        if (noCumplidas > 0) {
            motivo.append(" Además, hay ").append(noCumplidas)
                .append(noCumplidas == 1 ? " sesión sin cumplir." : " sesiones sin cumplir.");
        }
        return new Explicacion(motivo.toString(), viabilidad == null ? null : consejoAtrasado(resultado, viabilidad));
    }

    private static String consejoAtrasado(Resultado resultado, List<Viabilidad> viabilidad) {
        // 1. Lo que no entra por falta de tiempo libre es lo mas grave: no se arregla cumpliendo mas.
        Optional<Viabilidad> sobrecarga = viabilidad.stream()
            .filter(v -> "SOBRECARGA".equals(v.estado()))
            .max(Comparator.comparing(Viabilidad::minutosFaltantes));
        if (sobrecarga.isPresent()) {
            Viabilidad v = sobrecarga.get();
            return "Con el tiempo libre que tenés no alcanza para preparar " + v.materiaNombre() + ": faltan "
                + minutos(v.minutosFaltantes()) + ". Ampliá tu disponibilidad horaria y replanificá el plan.";
        }

        // 2. Una materia atrasada con evaluacion cercana: es la que hay que priorizar.
        Optional<ProgresoMateria> urgente = resultado.materias().stream()
            .filter(m -> faltante(m) > 0 && tieneEvaluacionCercana(m))
            .min(Comparator.comparing(ProgresoMateria::diasParaEvaluacion).thenComparing(ExplicadorProgreso::faltante, Comparator.reverseOrder()));
        if (urgente.isPresent()) {
            ProgresoMateria m = urgente.get();
            String inicio = m.materiaNombre() + " tiene una evaluación " + cuando(m.diasParaEvaluacion()) + ": empezá por ahí. ";
            Optional<Viabilidad> v = viabilidad.stream().filter(x -> x.materiaId().equals(m.materiaId())).findFirst();
            if (v.isPresent() && "AJUSTADO".equals(v.get().estado())) {
                return inicio + "El tiempo viene justo: necesitás " + minutos(v.get().minutosNecesarios()) + " y tenés "
                    + minutos(v.get().minutosDisponibles()) + ". Intentá no faltar a ninguna sesión.";
            }
            if (v.isPresent()) {
                return inicio + "Todavía llegás: necesitás " + minutos(v.get().minutosNecesarios()) + " y tenés "
                    + minutos(v.get().minutosDisponibles()) + ". Cumplí las próximas sesiones del plan.";
            }
            return inicio + "Cumplí las próximas sesiones del plan.";
        }

        // 3. Hay tiempo pero justo.
        if (viabilidad.stream().anyMatch(v -> "AJUSTADO".equals(v.estado()))) {
            return "Tu tiempo libre alcanza, pero justo. Cumplí las próximas sesiones y, si un día no podés, "
                + "avisalo en el asistente o en tu disponibilidad para que el plan se acomode.";
        }

        // 4. Tiempo de sobra.
        return "Tenés tiempo de sobra para ponerte al día: cumplí las próximas sesiones del plan. Si ya estudiaste "
            + "algo sin el cronómetro, registralo como estudio manual para que cuente.";
    }

    // Minutos que le faltan a la materia respecto de lo pedido hasta hoy (negativo si estudio de mas).
    private static int faltante(ProgresoMateria m) {
        return m.minutosPlanificados() - m.minutosRealizados();
    }

    private static boolean tieneEvaluacionCercana(ProgresoMateria m) {
        return m.diasParaEvaluacion() != null && m.diasParaEvaluacion() <= DIAS_EVALUACION_CERCANA;
    }

    private static String cuando(int dias) {
        return switch (dias) {
            case 0 -> "hoy";
            case 1 -> "mañana";
            default -> "en " + dias + " días";
        };
    }

    // 150 -> "2 h 30 min", 120 -> "2 h", 45 -> "45 min".
    static String minutos(int total) {
        int horas = total / 60;
        int resto = total % 60;
        if (horas == 0) {
            return resto + " min";
        }
        return resto == 0 ? horas + " h" : horas + " h " + resto + " min";
    }
}
