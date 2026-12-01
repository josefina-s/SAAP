package com.saap.planificacion.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.agente.ia.DesvioDetectado;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.agente.service.SeguimientoService;
import com.saap.common.util.ZonaHoraria;
import com.saap.planificacion.automatica.DetectorDesvio;
import com.saap.planificacion.automatica.DetectorDesvio.Accion;
import com.saap.planificacion.automatica.DetectorDesvio.ActividadDelPlan;
import com.saap.planificacion.automatica.DetectorDesvio.Decision;
import com.saap.planificacion.config.ReplanificacionAutomaticaProperties;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.repository.PlanEstudioRepository;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import com.saap.planificacion.service.PlanService.ResultadoAutomatico;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Replanificacion automatica (Fase B). Para un estudiante con plan ACTIVO:
//   1. barrido: las vencidas de dias cerrados pasan a NO_CUMPLIDA y los planes terminados a FINALIZADO;
//   2. detector: decide si el plan se desvio (calculo puro, sin IA);
//   3. si hay que replanificar, PlanService calcula la propuesta y
//        - con sobrecarga no la aplica y avisa (alerta SOBRECARGA_PLAN, a lo sumo una cada 48 h),
//        - si no cambia nada, no hace nada,
//        - si hay cambios, los aplica sin pedir confirmacion, guarda el historial (AUTOMATICA, DESVIO)
//          y avisa con una alerta REPLANIFICACION_AUTOMATICA.
// Cada paso va en su propia transaccion: el barrido se confirma antes de evaluar, y la alerta
// (que puede esperar a la IA) se crea despues, sin transaccion abierta. Es idempotente: una sola
// replanificacion automatica por dia y por plan, y las faltas ya atendidas no cuentan (referencia).
// Un conflicto de version con otra modificacion del plan no es un error: se ignora y se reintenta
// en el proximo ciclo. Con saap.replanificacion-automatica.habilitada=false no se hace nada, ni
// siquiera el barrido.
@Service
public class ReplanificacionAutomaticaService {

    private static final Logger log = LoggerFactory.getLogger(ReplanificacionAutomaticaService.class);

    static final String CLAVE_SOBRECARGA = "SOBRECARGA_PLAN";
    private static final Duration ESPERA_SOBRECARGA = Duration.ofHours(48);

    // Lo que devuelve verificar: si el plan se replanifico y un resumen para mostrarle al estudiante.
    public record Resultado(boolean replanificado, String resumen) {
        static final Resultado NADA = new Resultado(false, null);
    }

    // Lo que se decidio dentro de la transaccion y hay que avisar despues.
    private record Evaluacion(Integer planId, Decision decision, ResultadoAutomatico resultado) {
    }

    private final BarridoService barrido;
    private final PlanService planService;
    private final PlanEstudioRepository planRepository;
    private final RegistroReplanificacionRepository registroRepository;
    private final AlertaRepository alertaRepository;
    private final SeguimientoService seguimiento;
    private final ReplanificacionAutomaticaProperties propiedades;
    private final ObjectMapper json;
    private final Clock reloj;
    private final TransactionTemplate transaccion;
    private final DetectorDesvio detector = new DetectorDesvio();

    public ReplanificacionAutomaticaService(
        BarridoService barrido,
        PlanService planService,
        PlanEstudioRepository planRepository,
        RegistroReplanificacionRepository registroRepository,
        AlertaRepository alertaRepository,
        SeguimientoService seguimiento,
        ReplanificacionAutomaticaProperties propiedades,
        ObjectMapper json,
        Clock reloj,
        PlatformTransactionManager gestorTransacciones
    ) {
        this.barrido = barrido;
        this.planService = planService;
        this.planRepository = planRepository;
        this.registroRepository = registroRepository;
        this.alertaRepository = alertaRepository;
        this.seguimiento = seguimiento;
        this.propiedades = propiedades;
        this.json = json;
        this.reloj = reloj;
        this.transaccion = new TransactionTemplate(gestorTransacciones);
    }

    // Los estudiantes con plan activo: los unicos a los que se les hace el barrido y la evaluacion.
    public List<Integer> usuariosConPlanActivo() {
        return planRepository.findByEstado(EstadoPlan.ACTIVO).stream().map(PlanEstudio::getUsuarioId).distinct().toList();
    }

    public Resultado verificar(Integer usuarioId) {
        if (!propiedades.habilitada()) {
            return Resultado.NADA;
        }
        Evaluacion evaluacion;
        try {
            transaccion.executeWithoutResult(estado -> barrido.barrer(usuarioId));
            evaluacion = transaccion.execute(estado -> evaluarYReplanificar(usuarioId));
        } catch (ObjectOptimisticLockingFailureException ex) {
            log.info("Replanificacion automatica del usuario {}: el plan cambio al mismo tiempo, se reintenta en el proximo ciclo", usuarioId);
            return Resultado.NADA;
        } catch (InformacionInsuficienteException | PlanNoEncontradoException ex) {
            log.info("Replanificacion automatica del usuario {} omitida: {}", usuarioId, ex.getMessage());
            return Resultado.NADA;
        }
        if (evaluacion == null) {
            return Resultado.NADA;
        }
        return avisar(usuarioId, evaluacion);
    }

    // Detecta el desvio y, si corresponde, deja que PlanService replanifique. Va dentro de una transaccion.
    private Evaluacion evaluarYReplanificar(Integer usuarioId) {
        Optional<PlanEstudio> activo = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO);
        if (activo.isEmpty()) {
            return null; // sin plan activo (descartado, finalizado o reemplazado) no hay nada que evaluar
        }
        PlanEstudio plan = activo.get();
        LocalDate hoy = ZonaHoraria.ahoraLocal(reloj).toLocalDate();

        // Referencia: la ultima replanificacion (de cualquier origen) o, si no hubo, la creacion del plan.
        LocalDateTime referencia = ZonaHoraria.aLocal(plan.getFechaCreacion());
        Optional<LocalDateTime> ultima = registroRepository.findFirstByPlanIdOrderByFechaDesc(plan.getId())
            .map(r -> ZonaHoraria.aLocal(r.getFecha()));
        if (ultima.isPresent() && ultima.get().isAfter(referencia)) {
            referencia = ultima.get();
        }
        long automaticasHoy = registroRepository.countByPlanIdAndOrigenAndFechaGreaterThanEqual(
            plan.getId(), OrigenReplanificacion.AUTOMATICA, ZonaHoraria.aUtc(hoy.atStartOfDay()));

        List<ActividadDelPlan> actividades = plan.getActividades().stream()
            .map(a -> new ActividadDelPlan(a.getEstado(), ZonaHoraria.aLocal(a.getFechaFin()),
                (int) Duration.between(a.getFechaInicio(), a.getFechaFin()).toMinutes()))
            .toList();
        Decision decision = detector.decidir(actividades, referencia, hoy, propiedades.aParametros(), (int) automaticasHoy);
        if (decision.accion() != Accion.REPLANIFICAR) {
            return null;
        }
        ResultadoAutomatico resultado = planService.replanificarAutomaticamente(
            usuarioId, plan.getId(), "Replanificación automática: " + decision.razon());
        if (resultado.tipo() == ResultadoAutomatico.Tipo.APLICADA) {
            resolverAlertasDelDesvio(usuarioId, plan.getId());
        }
        return new Evaluacion(plan.getId(), decision, resultado);
    }

    // Al aplicar la replanificacion, los avisos de "sesiones vencidas" y "bajo cumplimiento" del plan que se
    // emitieron antes (por ejemplo, el seguimiento de las hh:00) ya no valen: ese desvio se reorganizo. Se
    // marcan como leidas, en la misma transaccion que aplica el cambio. No se tocan los demas tipos
    // (evaluacion proxima, sobrecarga), ni las alertas de otros planes o usuarios.
    private void resolverAlertasDelDesvio(Integer usuarioId, Integer planId) {
        LocalDateTime ahoraUtc = LocalDateTime.now(reloj);
        List<Alerta> resueltas = alertaRepository
            .findByUsuarioIdAndPlanIdAndLeidaFalseAndFechaLessThanEqual(usuarioId, planId, ahoraUtc).stream()
            .filter(a -> a.getClave() != null)
            .filter(a -> a.getClave().startsWith("SESIONES_VENCIDAS:") || a.getClave().startsWith("BAJO_CUMPLIMIENTO:"))
            .toList();
        resueltas.forEach(Alerta::marcarLeida);
        alertaRepository.saveAll(resueltas);
    }

    // Avisa lo que paso con una alerta (por reglas; la IA puede redactarla, con el mismo fallback de siempre).
    private Resultado avisar(Integer usuarioId, Evaluacion evaluacion) {
        Decision decision = evaluacion.decision();
        ResultadoAutomatico resultado = evaluacion.resultado();
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("razon", decision.razon());
        datos.put("actividadesIncumplidas", decision.actividadesIncumplidas());
        datos.put("actividadesPlanificadas", decision.actividadesPlanificadas());

        switch (resultado.tipo()) {
            case APLICADA -> {
                datos.put("agregadas", resultado.agregadas());
                datos.put("quitadas", resultado.quitadas());
                String resumen = "Se agregaron " + resultado.agregadas() + " y se quitaron " + resultado.quitadas() + " actividades.";
                seguimiento.emitir(usuarioId, evaluacion.planId(), new DesvioDetectado(
                    "REPLANIFICACION_AUTOMATICA", "REPLANIFICACION_AUTOMATICA",
                    "Tu plan se replanificó automáticamente porque " + decision.razon() + ". " + resumen,
                    "Revisá el calendario en Plan. Si el nuevo cronograma no te sirve, ajustá tu disponibilidad y recalculá.",
                    aJson(datos)), Duration.ZERO);
                return new Resultado(true, decision.razon() + ". " + resumen);
            }
            case SOBRECARGA -> {
                datos.put("faltanteMinutos", resultado.faltanteMinutos());
                String horas = String.format(Locale.forLanguageTag("es-AR"), "%.1f", resultado.faltanteMinutos() / 60.0);
                seguimiento.emitir(usuarioId, evaluacion.planId(), new DesvioDetectado(
                    CLAVE_SOBRECARGA, CLAVE_SOBRECARGA,
                    "Se desvió tu plan (" + decision.razon() + ") y, con tu disponibilidad actual, no alcanza para cubrirlo: faltan "
                        + horas + " h. No lo reorganicé para no dejarte un plan que no se puede cumplir.",
                    "Ampliá tu disponibilidad o cambiá la evaluación objetivo (o la fecha de fin del plan) y recalculá.",
                    aJson(datos)), ESPERA_SOBRECARGA);
                return Resultado.NADA;
            }
            default -> {
                return Resultado.NADA; // la propuesta no cambia nada: ni historial ni alerta
            }
        }
    }

    private String aJson(Map<String, Object> datos) {
        try {
            return json.writeValueAsString(datos);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}
