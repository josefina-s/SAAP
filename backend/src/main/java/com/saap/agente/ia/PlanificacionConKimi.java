package com.saap.agente.ia;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.planificacion.motor.EntradaMotor;
import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.Intervalo;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// BORRADOR, SIN USAR: que Kimi CALCULE el plan en lugar del motor de planificacion.
//
// Decision tomada (ver docs/07-decisiones-y-pendientes.md, pendiente 1): el plan lo calcula
// SIEMPRE el motor de planificacion y Kimi solo interpreta el pedido y lo explica. Esta clase
// es la alternativa que se evaluo y se dejo escrita por si la autora quiere probarla. Todo el
// codigo esta comentado a proposito: no se compila ni se ejecuta. Se verifico descomentandolo
// en una copia temporal: compila y su validacion tiene tests (la copia se borro).
//
// POR QUE EL MOTOR ES MEJOR PARA EL PLAN (resumen):
//  - Mismo resultado para los mismos datos: se puede probar con tests y explicar en la defensa.
//  - Una IA puede "alucinar": ubicar sesiones fuera de los horarios libres, superpuestas o
//    despues del examen. Por eso, aun asi, hay que validar todo lo que devuelve (ver validar()).
//  - Cada llamada cuesta tiempo y dinero, y si Kimi cae no habria plan: el motor es el fallback.
//
// COMO ACTIVARLA (3 pasos):
//  1. Descomentar esta clase completa (en IntelliJ: seleccionar todo y Ctrl+/ las lineas "// ").
//  2. En PlanService, separar la construccion de la entrada del calculo. Hoy el metodo privado
//     calcular(...) arma la EntradaMotor y llama al motor; hay que extraer una parte publica:
//
//         public EntradaMotor armarEntrada(Integer usuarioId, TipoPlan tipo, PlanEstudio plan, LocalDateTime ahora) { ... }
//
//     y un metodo para guardar sesiones ya calculadas, igual a confirmar(...) pero sin llamar al motor:
//
//         public PlanResponse confirmarSesiones(Integer usuarioId, TipoPlan tipo, List<SesionPlanificada> sesiones) { ... }
//
//     (hoy confirmar() RECALCULA con el motor en el servidor a proposito; para un plan de la IA habria
//     que guardar las sesiones que ya revisaste, revalidandolas con validar()).
//  3. En AgenteService.generarPlan(...), antes de llamar a planService.generar(...), si
//     saap.agente.plan-con-ia=true: pedirle el plan a esta clase y, si lanza AgenteNoDisponibleException
//     (o el plan no pasa la validacion), seguir con el motor:
//
//         if (planConKimi != null) {
//             try {
//                 EntradaMotor entrada = planService.armarEntrada(usuarioId, tipo, ...);
//                 List<Intervalo> huecos = ProyectorDisponibilidad.intervalosLibres(entrada.bloques(), ahora, ultimoDia);
//                 PlanPropuestoIA propuestaIA = planConKimi.calcular(entrada, huecos);
//                 ... armar la respuesta con propuestaIA.sesiones() y propuestaIA.explicacion() ...
//             } catch (AgenteNoDisponibleException ex) {
//                 // cae al motor, como siempre
//             }
//         }
//
// Tambien hay que agregar a application.yml:  saap.agente.plan-con-ia: ${SAAP_AGENTE_PLAN_CON_IA:false}
//
// ---------------------------------------------------------------------------------------------
//
// // Una sesion que propone la IA, con ids que tienen que existir en los datos del estudiante.
// // (Los huecos libres donde se puede estudiar los calcula ProyectorDisponibilidad, no la IA.)
// record SesionIA(Integer materiaId, Integer unidadId, Integer evaluacionId, LocalDateTime inicio, LocalDateTime fin) {
// }
//
// // El plan que devuelve la IA: sesiones y una explicacion de los criterios usados.
// record PlanPropuestoIA(List<SesionIA> sesiones, String explicacion) {
// }
//
// @Component
// @ConditionalOnProperty(name = "saap.agente.plan-con-ia", havingValue = "true")
// public class PlanificacionConKimi {
//
//     private static final int TOKENS = 3000;
//     private static final int SESION_MINIMA = 30;
//     private static final int SESION_MAXIMA = 120;
//
//     private final KimiAgenteIA kimi;
//     private final ObjectMapper json;
//
//     public PlanificacionConKimi(KimiAgenteIA kimi, ObjectMapper json) {
//         this.kimi = kimi;
//         this.json = json;
//     }
//
//     // Le pide a Kimi que reparta las sesiones en los huecos libres y valida lo que contesta.
//     // Lanza AgenteNoDisponibleException si Kimi falla o si el plan no es valido: quien llama
//     // sigue con el motor.
//     public PlanPropuestoIA calcular(EntradaMotor entrada, List<Intervalo> huecosLibres) {
//         JsonNode respuesta = kimi.completarJson(SISTEMA, List.of(), pedido(entrada, huecosLibres), TOKENS);
//
//         List<SesionIA> sesiones = new ArrayList<>();
//         try {
//             for (JsonNode nodo : respuesta.path("sesiones")) {
//                 sesiones.add(new SesionIA(
//                     nodo.path("materiaId").asInt(),
//                     nodo.path("unidadId").isNull() || nodo.path("unidadId").isMissingNode() ? null : nodo.path("unidadId").asInt(),
//                     nodo.path("evaluacionId").asInt(),
//                     LocalDateTime.parse(nodo.path("inicio").asText()),
//                     LocalDateTime.parse(nodo.path("fin").asText())));
//             }
//         } catch (DateTimeParseException ex) {
//             throw new AgenteNoDisponibleException("La IA devolvio una fecha invalida en el plan", ex);
//         }
//         validar(sesiones, entrada, huecosLibres);
//         return new PlanPropuestoIA(sesiones, respuesta.path("explicacion").asText(""));
//     }
//
//     // LO MAS IMPORTANTE: nada de lo que dice la IA se acepta sin revisarlo. Una sesion es valida si:
//     //  - tiene entre 30 y 120 minutos,
//     //  - entra completa dentro de UN hueco libre del estudiante,
//     //  - no se superpone con otra sesion,
//     //  - termina antes del dia de la evaluacion a la que prepara,
//     //  - y la materia, la unidad y la evaluacion existen y son coherentes entre si.
//     void validar(List<SesionIA> sesiones, EntradaMotor entrada, List<Intervalo> huecosLibres) {
//         if (sesiones.isEmpty()) {
//             throw new AgenteNoDisponibleException("La IA no propuso ninguna sesion");
//         }
//         List<SesionIA> ordenadas = sesiones.stream().sorted(Comparator.comparing(SesionIA::inicio)).toList();
//         SesionIA anterior = null;
//         for (SesionIA sesion : ordenadas) {
//             long minutos = new Intervalo(sesion.inicio(), sesion.fin()).minutos();
//             if (minutos < SESION_MINIMA || minutos > SESION_MAXIMA) {
//                 throw new AgenteNoDisponibleException("Sesion con duracion invalida: " + minutos + " minutos");
//             }
//             boolean entraEnUnHueco = huecosLibres.stream()
//                 .anyMatch(h -> !sesion.inicio().isBefore(h.inicio()) && !sesion.fin().isAfter(h.fin()));
//             if (!entraEnUnHueco) {
//                 throw new AgenteNoDisponibleException("Sesion fuera de los horarios libres: " + sesion.inicio());
//             }
//             if (anterior != null && sesion.inicio().isBefore(anterior.fin())) {
//                 throw new AgenteNoDisponibleException("Sesiones superpuestas: " + sesion.inicio());
//             }
//             MateriaEntrada materia = entrada.materias().stream().filter(m -> m.id().equals(sesion.materiaId())).findFirst()
//                 .orElseThrow(() -> new AgenteNoDisponibleException("Materia inexistente: " + sesion.materiaId()));
//             EvaluacionEntrada evaluacion = materia.evaluaciones().stream().filter(e -> e.id().equals(sesion.evaluacionId())).findFirst()
//                 .orElseThrow(() -> new AgenteNoDisponibleException("Evaluacion inexistente: " + sesion.evaluacionId()));
//             if (sesion.fin().isAfter(evaluacion.fecha().atStartOfDay())) {
//                 throw new AgenteNoDisponibleException("Sesion posterior a la evaluacion " + evaluacion.titulo());
//             }
//             if (sesion.unidadId() != null && materia.unidades().stream().noneMatch(u -> u.id().equals(sesion.unidadId()))) {
//                 throw new AgenteNoDisponibleException("Unidad inexistente: " + sesion.unidadId());
//             }
//             anterior = sesion;
//         }
//     }
//
//     // Los datos que ve la IA: materias, unidades con su avance, evaluaciones y los huecos libres.
//     private String pedido(EntradaMotor entrada, List<Intervalo> huecosLibres) {
//         Map<String, Object> datos = new LinkedHashMap<>();
//         datos.put("ahora", entrada.ahora().toString());
//         datos.put("tipoPlan", entrada.tipo().name());
//         List<Map<String, Object>> materias = new ArrayList<>();
//         for (MateriaEntrada materia : entrada.materias()) {
//             Map<String, Object> m = new LinkedHashMap<>();
//             m.put("id", materia.id());
//             m.put("nombre", materia.nombre());
//             m.put("dificultad", materia.dificultad());
//             List<Map<String, Object>> unidades = new ArrayList<>();
//             for (UnidadEntrada unidad : materia.unidades()) {
//                 unidades.add(Map.of("id", unidad.id(), "nombre", unidad.nombre(), "progreso", unidad.progreso(),
//                     "minutosYaCumplidos", unidad.minutosCumplidos()));
//             }
//             m.put("unidades", unidades);
//             List<Map<String, Object>> evaluaciones = new ArrayList<>();
//             for (EvaluacionEntrada evaluacion : materia.evaluaciones()) {
//                 Map<String, Object> e = new LinkedHashMap<>();
//                 e.put("id", evaluacion.id());
//                 e.put("titulo", evaluacion.titulo());
//                 e.put("fecha", evaluacion.fecha().toString());
//                 e.put("peso", evaluacion.peso());
//                 evaluaciones.add(e);
//             }
//             m.put("evaluaciones", evaluaciones);
//             materias.add(m);
//         }
//         datos.put("materias", materias);
//         datos.put("huecosLibres", huecosLibres.stream()
//             .map(h -> Map.of("inicio", h.inicio().toString(), "fin", h.fin().toString())).toList());
//         try {
//             return json.writeValueAsString(datos);
//         } catch (JsonProcessingException ex) {
//             throw new AgenteNoDisponibleException("No se pudo armar el pedido del plan", ex);
//         }
//     }
//
//     private static final String SISTEMA = """
//         Sos el planificador de estudio de SAAP. Recibís los datos de un estudiante (materias con sus unidades y el avance \
//         de cada una, evaluaciones con su fecha y peso) y la lista de HUECOS LIBRES donde puede estudiar. Armá un plan: \
//         repartí sesiones de estudio dentro de los huecos libres.
//
//         REGLAS (se validan una por una, y si alguna falla el plan se descarta):
//         - Cada sesión tiene entre 30 y 120 minutos y entra completa dentro de UN hueco libre.
//         - Las sesiones no se superponen entre sí.
//         - Cada sesión prepara una evaluación y debe terminar antes del día de esa evaluación.
//         - Usá solo ids de materias, unidades y evaluaciones que figuren en los datos.
//         - Prioridad: primero las evaluaciones más cercanas y, a igual fecha, las de más peso, más dificultad y más avance \
//         pendiente. Las horas que necesita cada unidad dependen de su dificultad y de lo que le falta (1 menos el progreso).
//         - tipoPlan POR_EXAMEN concentra el esfuerzo antes de las evaluaciones más próximas; APRENDIZAJE reparte el estudio \
//         de forma pareja a lo largo del período.
//         - No inventes huecos: usá exactamente los que se te dan.
//
//         Respondé SOLO con un objeto JSON: {"sesiones": [{"materiaId": 1, "unidadId": 11, "evaluacionId": 101, \
//         "inicio": "2026-10-27T18:00", "fin": "2026-10-27T20:00"}], "explicacion": "los criterios que usaste, en 2 o 3 oraciones"}
//         """;
// }
public final class PlanificacionConKimi {

    private PlanificacionConKimi() {
        // Solo documenta la alternativa; el codigo real esta comentado arriba (ver la nota del encabezado).
    }
}
