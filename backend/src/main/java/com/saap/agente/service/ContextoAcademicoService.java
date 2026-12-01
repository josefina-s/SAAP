package com.saap.agente.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.auth.repository.UsuarioRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.BloqueDisponibilidad;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.repository.BloqueDisponibilidadRepository;
import com.saap.planificacion.repository.PlanEstudioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Arma el "contexto academico" que se le pasa a la IA: un resumen en JSON de los datos
// del estudiante (materias, unidades, evaluaciones, plan, disponibilidad, horas
// estudiadas y alertas). Es la UNICA fuente de datos de la IA: no tiene acceso directo
// a la base, y por eso no puede ver datos de otro usuario ni inventar los de este.
// Se mantiene chico a proposito (pocas evaluaciones y sesiones) para ahorrar tokens.
@Service
@Transactional(readOnly = true)
public class ContextoAcademicoService {

    static final List<String> DIAS = List.of("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo");

    private final UsuarioRepository usuarioRepository;
    private final MateriaRepository materiaRepository;
    private final PlanEstudioRepository planRepository;
    private final BloqueDisponibilidadRepository bloqueRepository;
    private final AlertaRepository alertaRepository;
    private final DashboardService dashboardService;
    private final ObjectMapper json;
    private final Clock reloj;

    public ContextoAcademicoService(
        UsuarioRepository usuarioRepository,
        MateriaRepository materiaRepository,
        PlanEstudioRepository planRepository,
        BloqueDisponibilidadRepository bloqueRepository,
        AlertaRepository alertaRepository,
        DashboardService dashboardService,
        ObjectMapper json,
        Clock reloj
    ) {
        this.usuarioRepository = usuarioRepository;
        this.materiaRepository = materiaRepository;
        this.planRepository = planRepository;
        this.bloqueRepository = bloqueRepository;
        this.alertaRepository = alertaRepository;
        this.dashboardService = dashboardService;
        this.json = json;
        this.reloj = reloj;
    }

    public String construir(Integer usuarioId) {
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        LocalDate hoy = ahora.toLocalDate();

        Map<String, Object> contexto = new LinkedHashMap<>();
        contexto.put("hoy", hoy.toString());
        contexto.put("diaSemana", DIAS.get(hoy.getDayOfWeek().getValue() - 1));
        contexto.put("estudiante", usuarioRepository.findById(usuarioId).map(u -> u.getNombre()).orElse(""));

        List<Materia> materias = materiaRepository.findByUsuarioIdAndArchivada(usuarioId, false).stream()
            .filter(m -> m.getEstado() == EstadoMateria.CURSANDO)
            .toList();
        contexto.put("materias", materias.stream().map(m -> materia(m, hoy)).toList());
        contexto.put("plan", planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO)
            .map(plan -> plan(plan, materias, ahora)).orElse(null));
        contexto.put("disponibilidad", disponibilidad(usuarioId, hoy));
        contexto.put("estudioUltimos7Dias", estudioReciente(usuarioId, hoy));
        contexto.put("alertasNoLeidas", alertaRepository.findByUsuarioIdOrderByFechaDescIdDesc(usuarioId).stream()
            .filter(a -> !a.isLeida()).limit(5).map(Alerta::getMensaje).toList());

        try {
            return json.writeValueAsString(contexto);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo armar el contexto academico", ex);
        }
    }

    private Map<String, Object> materia(Materia materia, LocalDate hoy) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("id", materia.getId());
        datos.put("nombre", materia.getNombre());
        datos.put("dificultad", materia.getDificultad());
        List<Unidad> unidades = materia.getUnidades();
        datos.put("progresoPromedio", unidades.isEmpty() ? null
            : (int) Math.round(unidades.stream().mapToInt(Unidad::getProgreso).average().orElse(0)));
        datos.put("unidades", unidades.stream().map(u -> Map.of("nombre", u.getNombre(), "progreso", u.getProgreso())).toList());

        // Las proximas evaluaciones sin rendir y las ultimas con nota.
        List<Evaluacion> futuras = materia.getEvaluaciones().stream()
            .filter(e -> e.getNota() == null && !e.getFecha().isBefore(hoy))
            .sorted(Comparator.comparing(Evaluacion::getFecha)).limit(5).toList();
        List<Evaluacion> rendidas = materia.getEvaluaciones().stream()
            .filter(e -> e.getNota() != null)
            .sorted(Comparator.comparing(Evaluacion::getFecha).reversed()).limit(3).toList();
        List<Map<String, Object>> evaluaciones = new ArrayList<>();
        for (Evaluacion e : futuras) {
            evaluaciones.add(evaluacion(e, hoy));
        }
        for (Evaluacion e : rendidas) {
            evaluaciones.add(evaluacion(e, hoy));
        }
        datos.put("evaluaciones", evaluaciones);
        return datos;
    }

    private Map<String, Object> evaluacion(Evaluacion e, LocalDate hoy) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("id", e.getId());
        datos.put("titulo", e.getTitulo());
        datos.put("tipo", e.getTipo().name());
        datos.put("fecha", e.getFecha().toString());
        datos.put("peso", e.getPeso());
        datos.put("diasRestantes", ChronoUnit.DAYS.between(hoy, e.getFecha()));
        datos.put("nota", e.getNota());
        return datos;
    }

    private Map<String, Object> plan(PlanEstudio plan, List<Materia> materias, LocalDateTime ahora) {
        Map<Integer, String> nombres = new HashMap<>();
        materias.forEach(m -> nombres.put(m.getId(), m.getNombre()));

        int cumplidas = 0;
        int noCumplidas = 0;
        int pendientes = 0;
        List<ActividadPlanificada> proximas = new ArrayList<>();
        for (ActividadPlanificada a : plan.getActividades()) {
            boolean vencida = !ZonaHoraria.aLocal(a.getFechaFin()).isAfter(ahora);
            if (a.getEstado() == EstadoActividad.CUMPLIDA) {
                cumplidas++;
            } else if (a.getEstado() == EstadoActividad.NO_CUMPLIDA || (a.getEstado() == EstadoActividad.PENDIENTE && vencida)) {
                noCumplidas++;
            } else if (a.getEstado() == EstadoActividad.PENDIENTE) {
                pendientes++;
                proximas.add(a);
            }
        }
        proximas.sort(Comparator.comparing(ActividadPlanificada::getFechaInicio));

        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("tipo", plan.getTipo().name());
        datos.put("desde", plan.getFechaInicio().toString());
        datos.put("hasta", plan.getFechaFin().toString());
        datos.put("objetivoHorasDiarias", plan.getObjetivoHorasDiarias());
        datos.put("objetivoHorasSemanales", plan.getObjetivoHorasSemanales());
        datos.put("sesionesCumplidas", cumplidas);
        datos.put("sesionesNoCumplidas", noCumplidas);
        datos.put("sesionesPendientes", pendientes);
        datos.put("proximasSesiones", proximas.stream().limit(8).map(a -> {
            Map<String, Object> sesion = new LinkedHashMap<>();
            sesion.put("materia", nombres.getOrDefault(a.getMateriaId(), "?"));
            sesion.put("inicio", ZonaHoraria.aLocal(a.getFechaInicio()).toString());
            sesion.put("fin", ZonaHoraria.aLocal(a.getFechaFin()).toString());
            return sesion;
        }).toList());
        return datos;
    }

    private Map<String, Object> disponibilidad(Integer usuarioId, LocalDate hoy) {
        List<BloqueDisponibilidad> bloques = bloqueRepository.findByUsuarioId(usuarioId);
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("semanaTipo", bloques.stream().filter(BloqueDisponibilidad::isRecurrente)
            .sorted(Comparator.comparing(BloqueDisponibilidad::getDiaSemana).thenComparing(BloqueDisponibilidad::getHoraInicio))
            .map(b -> Map.of(
                "dia", DIAS.get(b.getDiaSemana() - 1),
                "desde", b.getHoraInicio().toString(),
                "hasta", b.getHoraFin().toString(),
                "disponible", b.isEsDisponible()))
            .toList());
        datos.put("excepcionesProximas", bloques.stream()
            .filter(b -> !b.isRecurrente() && !b.getFecha().isBefore(hoy))
            .sorted(Comparator.comparing(BloqueDisponibilidad::getFecha).thenComparing(BloqueDisponibilidad::getHoraInicio))
            .limit(10)
            .map(b -> Map.of(
                "fecha", b.getFecha().toString(),
                "desde", b.getHoraInicio().toString(),
                "hasta", b.getHoraFin().toString(),
                "disponible", b.isEsDisponible()))
            .toList());
        return datos;
    }

    private Map<String, Object> estudioReciente(Integer usuarioId, LocalDate hoy) {
        DashboardResponse dashboard = dashboardService.obtener(usuarioId, hoy.minusDays(6), hoy, null);
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("minutos", dashboard.horas().minutosTotales());
        datos.put("sesiones", dashboard.horas().sesiones());
        datos.put("porMateria", dashboard.horas().porMateria().stream()
            .map(m -> Map.of("materia", m.materiaNombre(), "minutos", m.minutos())).toList());
        return datos;
    }
}
