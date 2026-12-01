package com.saap.agente.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.agente.ia.AgenteIA;
import com.saap.agente.ia.AgenteNoDisponibleException;
import com.saap.agente.ia.AlertaRedactada;
import com.saap.agente.ia.DesvioDetectado;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.repository.PlanEstudioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

// CU-06: agente de seguimiento. Evalua el avance del estudiante frente a su plan y, si
// encuentra un desvio relevante, genera una alerta con una explicacion y una accion sugerida.
//
// Los desvios los detectan REGLAS (no la IA), asi son predecibles y se pueden probar:
//   SESIONES_VENCIDAS     - varias sesiones del plan pasaron sin marcarse como cumplidas
//   BAJO_CUMPLIMIENTO     - en los ultimos 14 dias se cumplio menos de la mitad de lo planificado
//   EVALUACION_PROXIMA    - una evaluacion esta cerca y hay poco avance y poco estudio reciente
// La IA solo REDACTA la alerta a partir de esos datos. Si falla (E1), la alerta sale igual con
// el texto basico de las reglas (generada_con_ia = false) y mas tarde se reintenta la redaccion.
//
// No se repite la misma alerta: cada desvio tiene una clave y un tiempo de espera.
// Sin desvios relevantes no se genera ninguna alerta (flujo alternativo A).
@Service
public class SeguimientoService {

    private static final Logger log = LoggerFactory.getLogger(SeguimientoService.class);

    private static final int DIAS_VENTANA_CUMPLIMIENTO = 14;
    private static final int MINIMO_ACTIVIDADES_CUMPLIMIENTO = 4;
    private static final int PORCENTAJE_MINIMO = 50;
    private static final int DIAS_EVALUACION_PROXIMA = 7;
    private static final int PROGRESO_MINIMO = 60;
    private static final int MINUTOS_MINIMOS_SEMANA = 120;
    private static final Duration ESPERA_DIARIA = Duration.ofHours(24);
    private static final Duration ESPERA_SEMANAL = Duration.ofDays(7);
    // Clave de la alerta que crea la replanificacion automatica (ver ReplanificacionAutomaticaService).
    public static final String CLAVE_REPLANIFICACION_AUTOMATICA = "REPLANIFICACION_AUTOMATICA";

    // Un desvio detectado, con su plan y el tiempo que hay que esperar antes de repetirlo.
    private record Desvio(DesvioDetectado datos, Integer planId, Duration espera) {
    }

    private final PlanEstudioRepository planRepository;
    private final MateriaRepository materiaRepository;
    private final DashboardService dashboardService;
    private final AlertaRepository alertaRepository;
    private final RegistroReplanificacionRepository registroRepository;
    private final AgenteIA agente;
    private final ObjectMapper json;
    private final Clock reloj;
    private final TransactionTemplate transaccion;
    private final int umbralSesionesVencidas;

    public SeguimientoService(
        PlanEstudioRepository planRepository,
        MateriaRepository materiaRepository,
        DashboardService dashboardService,
        AlertaRepository alertaRepository,
        RegistroReplanificacionRepository registroRepository,
        AgenteIA agente,
        ObjectMapper json,
        Clock reloj,
        PlatformTransactionManager gestorTransacciones,
        @Value("${saap.seguimiento.umbral-sesiones-vencidas:2}") int umbralSesionesVencidas
    ) {
        this.planRepository = planRepository;
        this.materiaRepository = materiaRepository;
        this.dashboardService = dashboardService;
        this.alertaRepository = alertaRepository;
        this.registroRepository = registroRepository;
        this.agente = agente;
        this.json = json;
        this.reloj = reloj;
        this.transaccion = new TransactionTemplate(gestorTransacciones);
        this.umbralSesionesVencidas = umbralSesionesVencidas;
    }

    // Los usuarios que tienen un plan activo: los unicos a los que se les hace seguimiento.
    public List<Integer> usuariosConPlanActivo() {
        return planRepository.findByEstado(EstadoPlan.ACTIVO).stream().map(PlanEstudio::getUsuarioId).distinct().toList();
    }

    // Evalua a un estudiante y devuelve las alertas nuevas (puede no haber ninguna).
    // No es una unica transaccion a proposito: detectar lee la base de datos, y redactar con
    // la IA puede tardar, asi que no debe tener abierta una conexion mientras espera.
    public List<Alerta> evaluar(Integer usuarioId) {
        LocalDateTime ahoraUtc = LocalDateTime.now(reloj);
        List<Desvio> desvios = transaccion.execute(estado -> detectar(usuarioId));
        List<Alerta> nuevas = new ArrayList<>();
        if (desvios == null) {
            return nuevas;
        }
        for (Desvio desvio : desvios) {
            String clave = desvio.datos().clave();
            if (alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(usuarioId, clave, ahoraUtc.minus(desvio.espera()))) {
                continue; // ya se aviso hace poco
            }
            nuevas.add(alertaRepository.save(crearAlerta(usuarioId, desvio, ahoraUtc)));
        }
        return nuevas;
    }

    // Emite una alerta con una clave dada (la usa la replanificacion automatica): no se repite si ya hubo
    // una con esa clave dentro de "espera"; la IA la redacta y, si no esta disponible (E1), sale con
    // el texto basico. Devuelve vacio si no se emitio por la espera.
    public Optional<Alerta> emitir(Integer usuarioId, Integer planId, DesvioDetectado datos, Duration espera) {
        LocalDateTime ahoraUtc = LocalDateTime.now(reloj);
        if (alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(usuarioId, datos.clave(), ahoraUtc.minus(espera))) {
            return Optional.empty();
        }
        return Optional.of(alertaRepository.save(crearAlerta(usuarioId, new Desvio(datos, planId, espera), ahoraUtc)));
    }

    // CU-06 E1: las alertas que salieron con el texto basico porque la IA fallo se redactan de nuevo
    // cuando la IA vuelve a estar disponible (solo las de las ultimas 24 horas y sin leer).
    public int reintentarExplicaciones() {
        LocalDateTime desde = LocalDateTime.now(reloj).minusHours(24);
        int mejoradas = 0;
        for (Alerta alerta : alertaRepository.findByGeneradaConIaFalseAndLeidaFalseAndFechaAfter(desde)) {
            String clave = alerta.getClave() == null ? "" : alerta.getClave();
            DesvioDetectado desvio = new DesvioDetectado(clave, clave.split(":")[0], alerta.getMensaje(), alerta.getSugerencia(), "{}");
            try {
                AlertaRedactada texto = agente.redactarAlerta(desvio);
                alerta.reemplazarTexto(texto.mensaje(), texto.sugerencia());
                alertaRepository.save(alerta);
                mejoradas++;
            } catch (AgenteNoDisponibleException ex) {
                break; // si la IA sigue caida, no tiene sentido probar con el resto
            }
        }
        return mejoradas;
    }

    // ---- Deteccion de desvios (reglas) --------------------------------------------------

    private List<Desvio> detectar(Integer usuarioId) {
        Optional<PlanEstudio> activo = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO);
        if (activo.isEmpty()) {
            return List.of();
        }
        PlanEstudio plan = activo.get();
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        LocalDate hoy = ahora.toLocalDate();
        Map<Integer, String> nombres = new HashMap<>();
        List<Materia> materias = materiaRepository.findByUsuarioId(usuarioId);
        materias.forEach(m -> nombres.put(m.getId(), m.getNombre()));

        List<Desvio> desvios = new ArrayList<>();
        boolean hayVencidas = sesionesVencidas(plan, ahora, nombres, desvios);
        if (!hayVencidas) {
            bajoCumplimiento(usuarioId, plan, hoy, desvios);
        }
        evaluacionesProximas(usuarioId, plan, materias, hoy, desvios);
        return desvios;
    }

    // Sesiones del plan cuyo horario ya paso sin cumplirse: el estudiante tiene que decir si las hizo
    // o replanificar. Cuentan las dos cosas, para que no haya un hueco entre el seguimiento y el barrido
    // de la replanificacion automatica (que marca NO_CUMPLIDA lo vencido unos minutos despues):
    //  - las PENDIENTE cuyo horario ya paso, y
    //  - las NO_CUMPLIDA posteriores a la ultima replanificacion (las anteriores ya se atendieron).
    // Si la replanificacion automatica ya aviso hoy, no se emite este aviso: seria el mismo desvio dos veces.
    private boolean sesionesVencidas(PlanEstudio plan, LocalDateTime ahora, Map<Integer, String> nombres, List<Desvio> desvios) {
        LocalDateTime referenciaUtc = registroRepository.findFirstByPlanIdOrderByFechaDesc(plan.getId())
            .map(r -> r.getFecha().isAfter(plan.getFechaCreacion()) ? r.getFecha() : plan.getFechaCreacion())
            .orElse(plan.getFechaCreacion());
        List<ActividadPlanificada> vencidas = plan.getActividades().stream()
            .filter(a -> !ZonaHoraria.aLocal(a.getFechaFin()).isAfter(ahora))
            .filter(a -> a.getEstado() == EstadoActividad.PENDIENTE
                || (a.getEstado() == EstadoActividad.NO_CUMPLIDA && a.getFechaFin().isAfter(referenciaUtc)))
            .sorted(Comparator.comparing(ActividadPlanificada::getFechaInicio))
            .toList();
        if (vencidas.size() < umbralSesionesVencidas) {
            return false;
        }
        LocalDateTime inicioDeHoyUtc = ZonaHoraria.aUtc(ahora.toLocalDate().atStartOfDay());
        if (alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(plan.getUsuarioId(), CLAVE_REPLANIFICACION_AUTOMATICA, inicioDeHoyUtc)) {
            return true; // ya se aviso (y se reorganizo el plan): tampoco hace falta mirar el cumplimiento
        }
        String materias = vencidas.stream().map(a -> nombres.getOrDefault(a.getMateriaId(), "?")).distinct().limit(3)
            .collect(Collectors.joining(", "));
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("cantidad", vencidas.size());
        datos.put("materias", materias);
        datos.put("masAntigua", ZonaHoraria.aLocal(vencidas.get(0).getFechaInicio()).toLocalDate().toString());
        desvios.add(new Desvio(new DesvioDetectado(
            "SESIONES_VENCIDAS:" + plan.getId() + ":" + vencidas.size(), "SESIONES_VENCIDAS",
            "Tenés " + vencidas.size() + " sesiones del plan que ya pasaron sin marcarse como cumplidas (" + materias + ").",
            "Marcá cuáles no pudiste hacer y replanificá para reacomodar lo que falta.",
            aJson(datos)), plan.getId(), ESPERA_DIARIA));
        return true;
    }

    private void bajoCumplimiento(Integer usuarioId, PlanEstudio plan, LocalDate hoy, List<Desvio> desvios) {
        DashboardResponse.Cumplimiento c = dashboardService
            .obtener(usuarioId, hoy.minusDays(DIAS_VENTANA_CUMPLIMIENTO - 1), hoy, null).cumplimiento();
        int vencidas = c.cumplidas() + c.noCumplidas();
        if (vencidas < MINIMO_ACTIVIDADES_CUMPLIMIENTO || c.porcentaje() == null || c.porcentaje() >= PORCENTAJE_MINIMO) {
            return;
        }
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("porcentaje", c.porcentaje());
        datos.put("cumplidas", c.cumplidas());
        datos.put("sesionesVencidas", vencidas);
        datos.put("dias", DIAS_VENTANA_CUMPLIMIENTO);
        String semana = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
        desvios.add(new Desvio(new DesvioDetectado(
            "BAJO_CUMPLIMIENTO:" + plan.getId() + ":" + semana, "BAJO_CUMPLIMIENTO",
            "En los últimos " + DIAS_VENTANA_CUMPLIMIENTO + " días cumpliste el " + c.porcentaje() + "% de las sesiones planificadas ("
                + c.cumplidas() + " de " + vencidas + ").",
            "Probá con un plan más liviano o ajustá tu disponibilidad y replanificá.",
            aJson(datos)), plan.getId(), ESPERA_SEMANAL));
    }

    // Evaluacion cercana con poco avance en las unidades y poco estudio en la ultima semana.
    private void evaluacionesProximas(Integer usuarioId, PlanEstudio plan, List<Materia> materias, LocalDate hoy, List<Desvio> desvios) {
        Map<Integer, Integer> minutosPorMateria = new HashMap<>();
        dashboardService.obtener(usuarioId, hoy.minusDays(6), hoy, null).horas().porMateria()
            .forEach(m -> minutosPorMateria.put(m.materiaId(), m.minutos()));

        for (Materia materia : materias) {
            if (materia.isArchivada() || materia.getEstado() != EstadoMateria.CURSANDO) {
                continue;
            }
            Integer progreso = materia.getUnidades().isEmpty() ? null
                : (int) Math.round(materia.getUnidades().stream().mapToInt(Unidad::getProgreso).average().orElse(0));
            int minutos = minutosPorMateria.getOrDefault(materia.getId(), 0);
            for (Evaluacion evaluacion : materia.getEvaluaciones()) {
                long dias = ChronoUnit.DAYS.between(hoy, evaluacion.getFecha());
                boolean cerca = evaluacion.getNota() == null && dias >= 1 && dias <= DIAS_EVALUACION_PROXIMA;
                boolean pocoAvance = progreso == null || progreso < PROGRESO_MINIMO;
                if (!cerca || !pocoAvance || minutos >= MINUTOS_MINIMOS_SEMANA) {
                    continue;
                }
                Map<String, Object> datos = new LinkedHashMap<>();
                datos.put("materia", materia.getNombre());
                datos.put("evaluacion", evaluacion.getTitulo());
                datos.put("diasRestantes", dias);
                datos.put("progresoPromedio", progreso);
                datos.put("minutosEstudiadosUltimos7Dias", minutos);
                String avance = progreso == null ? "" : " y tus unidades van en " + progreso + "%";
                desvios.add(new Desvio(new DesvioDetectado(
                    "EVALUACION_PROXIMA:" + evaluacion.getId(), "EVALUACION_PROXIMA",
                    "Se acerca " + evaluacion.getTitulo() + " de " + materia.getNombre() + " (en " + dias + (dias == 1 ? " día)" : " días)")
                        + avance + ", con " + tiempo(minutos) + " de estudio en la última semana.",
                    "Dedicale tiempo a " + materia.getNombre() + " en los próximos días: replanificá para darle prioridad.",
                    aJson(datos)), plan.getId(), ESPERA_DIARIA));
            }
        }
    }

    // ---- Creacion de la alerta ---------------------------------------------------------------

    // La IA redacta; si no esta disponible (E1), sale con el texto basico de las reglas.
    private Alerta crearAlerta(Integer usuarioId, Desvio desvio, LocalDateTime ahoraUtc) {
        DesvioDetectado d = desvio.datos();
        try {
            AlertaRedactada texto = agente.redactarAlerta(d);
            return new Alerta(usuarioId, desvio.planId(), ahoraUtc, texto.mensaje(), texto.sugerencia(), true, d.clave());
        } catch (AgenteNoDisponibleException ex) {
            log.info("Alerta {} sin IA: se usa el texto basico", d.clave());
            return new Alerta(usuarioId, desvio.planId(), ahoraUtc, d.mensajeBase(), d.sugerenciaBase(), false, d.clave());
        }
    }

    private String aJson(Map<String, Object> datos) {
        try {
            return json.writeValueAsString(datos);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private String tiempo(int minutos) {
        return minutos < 60 ? minutos + " min" : (minutos / 60) + " h" + (minutos % 60 == 0 ? "" : " " + (minutos % 60) + " min");
    }
}
