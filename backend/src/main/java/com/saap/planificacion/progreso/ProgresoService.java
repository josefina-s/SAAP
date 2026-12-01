package com.saap.planificacion.progreso;

import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.config.ProgresoProperties;
import com.saap.planificacion.dto.InformeObjetivoResponse;
import com.saap.planificacion.dto.ProgresoResponse;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.progreso.CalculadorProgreso.Actividad;
import com.saap.planificacion.progreso.CalculadorProgreso.MateriaDato;
import com.saap.planificacion.progreso.CalculadorProgreso.Resultado;
import com.saap.planificacion.progreso.CalculadorProgreso.Sesion;
import com.saap.planificacion.progreso.ExplicadorProgreso.Explicacion;
import com.saap.planificacion.progreso.ExplicadorProgreso.Viabilidad;
import com.saap.planificacion.repository.PlanEstudioRepository;
import com.saap.planificacion.service.PlanService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Pantalla "Progreso del plan" (Fase C): junta los datos y se los pasa a CalculadorProgreso, que hace
// las cuentas. Es de solo lectura: no guarda nada. Todo se filtra por el usuario autenticado: un plan
// de otro usuario responde como si no existiera (PlanNoEncontradoException, 404).
@Service
@Transactional(readOnly = true)
public class ProgresoService {

    private final PlanEstudioRepository planRepository;
    private final MateriaRepository materiaRepository;
    private final SesionEstudioRepository sesionRepository;
    private final PlanService planService;
    private final Clock reloj;
    private final int cumplidoMaxSesionMin;
    private final ProgresoProperties propiedades;

    public ProgresoService(PlanEstudioRepository planRepository, MateriaRepository materiaRepository,
                           SesionEstudioRepository sesionRepository, PlanService planService, Clock reloj,
                           ConfiguracionMotor configuracion, ProgresoProperties propiedades) {
        this.planRepository = planRepository;
        this.materiaRepository = materiaRepository;
        this.sesionRepository = sesionRepository;
        this.planService = planService;
        this.reloj = reloj;
        this.cumplidoMaxSesionMin = configuracion.cumplidoMaxSesionMin();
        this.propiedades = propiedades;
    }

    public ProgresoResponse obtener(Integer usuarioId, Integer planId) {
        PlanEstudio plan = planRepository.findByIdAndUsuarioId(planId, usuarioId).orElseThrow(() -> new PlanNoEncontradoException("No se encontró ese plan de estudio"));

        // Hasta cuando se mide: hoy, o la fecha de cierre si el plan ya termino o se elimino
        // (lo que quedo pendiente despues de cerrarlo no cuenta como atrasado).
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        if (plan.getFechaCierre() != null && ZonaHoraria.aLocal(plan.getFechaCierre()).isBefore(ahora)) {
            ahora = ZonaHoraria.aLocal(plan.getFechaCierre());
        }

        List<Materia> materias = materiaRepository.findByUsuarioId(usuarioId);
        Map<Integer, String> nombreDeUnidad = new HashMap<>();
        List<MateriaDato> datosMaterias = materias.stream().map(m -> {
            m.getUnidades().forEach(u -> nombreDeUnidad.put(u.getId(), u.getNombre()));
            return new MateriaDato(m.getId(), m.getNombre(),
                m.getUnidades().stream().map(Unidad::getProgreso).map(Short::intValue).toList(),
                m.getEvaluaciones().stream().map(Evaluacion::getFecha).toList());
        }).toList();

        List<Actividad> actividades = plan.getActividades().stream()
            .map(a -> aActividad(a, nombreDeUnidad.get(a.getUnidadId())))
            .toList();

        Resultado resultado = CalculadorProgreso.calcular(ahora, propiedades.aParametros(), actividades,
            sesionesDelPeriodo(plan, materias, ahora), datosMaterias);

        // La viabilidad solo tiene sentido para un plan vigente.
        List<InformeObjetivoResponse> viabilidad = plan.getEstado() == EstadoPlan.ACTIVO ? planService.viabilidad(usuarioId, planId) : null;

        Explicacion explicacion = ExplicadorProgreso.explicar(resultado, viabilidad == null ? null : viabilidad.stream()
            .map(ProgresoService::aViabilidad).toList());

        return new ProgresoResponse(plan.getId(), plan.getEstado().name(), resultado,
            planService.listarReplanificaciones(usuarioId, planId), viabilidad, explicacion);
    }

    // Sesiones cerradas del usuario que importan para este plan: las vinculadas a una actividad del plan y
    // las demas que ocurrieron entre el inicio del plan y "ahora". Cada sesion cuenta como maximo
    // cumplidoMaxSesionMin minutos (el mismo tope que usa el motor).
    private List<Sesion> sesionesDelPeriodo(PlanEstudio plan, List<Materia> materias, LocalDateTime ahora) {
        if (materias.isEmpty()) {
            return List.of();
        }
        Set<Integer> idsDelPlan = new HashSet<>();
        plan.getActividades().forEach(a -> idsDelPlan.add(a.getId()));
        LocalDate desde = plan.getFechaInicio();

        return sesionRepository.findByMateriaIdInAndEstadoIn(
                materias.stream().map(Materia::getId).toList(), List.of(EstadoSesion.FINALIZADA, EstadoSesion.INTERRUMPIDA))
            .stream()
            .filter(s -> s.getDuracionMinutos() != null && s.getDuracionMinutos() > 0)
            .filter(s -> (s.getActividadId() != null && idsDelPlan.contains(s.getActividadId())) || enElPeriodo(s, desde, ahora))
            .map(s -> new Sesion(s.getActividadId(), Math.min(s.getDuracionMinutos(), cumplidoMaxSesionMin)))
            .toList();
    }

    private boolean enElPeriodo(SesionEstudio sesion, LocalDate desde, LocalDateTime hasta) {
        LocalDateTime inicio = ZonaHoraria.aLocal(sesion.getFechaInicio());
        return !inicio.toLocalDate().isBefore(desde) && !inicio.isAfter(hasta);
    }

    // El explicador trabaja en minutos enteros.
    private static Viabilidad aViabilidad(InformeObjetivoResponse informe) {
        return new Viabilidad(informe.materiaId(), informe.materiaNombre(), informe.estado(),
            minutos(informe.horasNecesarias()), minutos(informe.horasDisponibles()), minutos(informe.horasFaltantes()));
    }

    private static int minutos(BigDecimal horas) {
        return horas.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private Actividad aActividad(ActividadPlanificada a, String unidadNombre) {
        return new Actividad(a.getId(), a.getMateriaId(), unidadNombre, a.getTipo(), a.getEstado(),
            ZonaHoraria.aLocal(a.getFechaInicio()), ZonaHoraria.aLocal(a.getFechaFin()),
            a.getFechaEstado() == null ? null : ZonaHoraria.aLocal(a.getFechaEstado()), a.getReplanificacionId());
    }
}
