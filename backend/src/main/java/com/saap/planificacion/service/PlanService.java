package com.saap.planificacion.service;

import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.dto.ActividadResponse;
import com.saap.planificacion.dto.EventoPlanRequest;
import com.saap.planificacion.dto.InformeObjetivoResponse;
import com.saap.planificacion.dto.MetaSemanalResponse;
import com.saap.planificacion.dto.PlanRequest;
import com.saap.planificacion.dto.PlanResponse;
import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.ReplanificacionResponse;
import com.saap.planificacion.dto.SeleccionMateriaRequest;
import com.saap.planificacion.dto.SeleccionMateriaResponse;
import com.saap.planificacion.dto.SobrecargaResponse;
import com.saap.planificacion.excepcion.ActividadNoEncontradaException;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.excepcion.SolicitudPlanInvalidaException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.BloqueDisponibilidad;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.AlcancePlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.TipoActividad;
import com.saap.planificacion.model.PlanUnidad;
import com.saap.planificacion.motor.ComparadorPlanes;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.motor.EntradaMotor;
import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;
import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.MotorPlanificacion;
import com.saap.planificacion.motor.ResultadoMotor;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import com.saap.planificacion.repository.BloqueDisponibilidadRepository;
import com.saap.planificacion.dto.ReplanificacionHistorialResponse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.saap.planificacion.model.MotivoReplanificacion;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.RegistroReplanificacion;
import com.saap.planificacion.repository.PlanEstudioRepository;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// CU-03 (generar plan) y CU-04 (replanificar). Este servicio conoce la base
// de datos: arma la entrada del motor desde las entidades, llama al motor
// (que hace el calculo) y guarda el resultado.
//
// Generar y replanificar son en dos pasos, como pide el caso de uso:
//   1. proponer: calcula y devuelve la propuesta, sin tocar el plan.
//   2. confirmar / actualizar: vuelve a calcular y guarda. Se recalcula en el
//      servidor, en lugar de aceptar un cronograma enviado por el cliente.
//
// El plan puede ser AUTOMATICO (todas las materias en curso) o PERSONALIZADO
// (el estudiante elige que materias y temas incluir). En los dos casos el tipo
// (POR_EXAMEN o APRENDIZAJE) es uno solo para todo el plan. Lo elegido se guarda
// con el plan para que al replanificar siga siendo lo mismo.
@Service
@Transactional
public class PlanService {

    // Eventos que pueden disparar la replanificacion (CU-04 paso 1).
    private enum Evento {
        SESION_NO_CUMPLIDA,
        CAMBIO_DISPONIBILIDAD,
        CAMBIO_EVALUACION
    }

    // Resultado de recalcular el plan activo: lo que propone el motor, la
    // diferencia contra lo pendiente, y a que actividad guardada corresponde
    // cada sesion anterior (comparando por identidad del objeto).
    private record Replanificacion(
        PlanEstudio plan,
        LocalDateTime ahora,
        ResultadoMotor resultado,
        ComparadorPlanes.Comparacion cambios,
        Map<SesionPlanificada, ActividadPlanificada> actividadPorSesion,
        Map<Integer, Integer> evaluacionNuevaPorUnidad
    ) {
    }

    // Lo que devuelve calcular: el resultado del motor (con los avisos del servicio agregados) y,
    // en un plan personalizado, las unidades cuya evaluacion objetivo ya no era futura y pasaron a
    // la siguiente (unidadId -> evaluacionId nueva).
    private record Calculo(ResultadoMotor resultado, Map<Integer, Integer> evaluacionNuevaPorUnidad) {
    }

    // Lo que se pidio, ya validado: el tipo de plan, lo elegido por el estudiante si es
    // personalizado (null en un plan automatico), las fechas (fechaFin solo en el plan por
    // aprendizaje) y los topes de horas (null = sin tope).
    private record Pedido(
        TipoPlan tipo, List<PlanUnidad> selecciones, LocalDate fechaInicio, LocalDate fechaFin,
        BigDecimal topeHorasDiarias, BigDecimal topeHorasSemanales
    ) {

        // El pedido con el que se armo un plan guardado: asi al replanificar se usa el mismo alcance.
        static Pedido de(PlanEstudio plan) {
            List<PlanUnidad> selecciones = plan.getAlcance() == AlcancePlan.PERSONALIZADO ? plan.getUnidades() : null;
            LocalDate fechaFin = plan.getTipo() == TipoPlan.APRENDIZAJE ? plan.getFechaFin() : null;
            return new Pedido(plan.getTipo(), selecciones, plan.getFechaInicio(), fechaFin,
                plan.getTopeHorasDiarias(), plan.getTopeHorasSemanales());
        }
    }

    private final MateriaRepository materiaRepository;
    private final BloqueDisponibilidadRepository bloqueRepository;
    private final PlanEstudioRepository planRepository;
    private final SesionEstudioRepository sesionRepository;
    private final ActividadPlanificadaRepository actividadRepository;
    private final RegistroReplanificacionRepository registroRepository;
    private final Clock reloj;
    private final MotorPlanificacion motor;
    private final int cumplidoMaxSesionMin;
    private final int congelamientoHoras;
    private final TransactionTemplate transaccion;
    private final EntityManager entityManager;

    public PlanService(
        MateriaRepository materiaRepository,
        BloqueDisponibilidadRepository bloqueRepository,
        PlanEstudioRepository planRepository,
        SesionEstudioRepository sesionRepository,
        ActividadPlanificadaRepository actividadRepository,
        RegistroReplanificacionRepository registroRepository,
        Clock reloj,
        ConfiguracionMotor configuracion,
        PlatformTransactionManager gestorTransacciones,
        EntityManager entityManager
    ) {
        this.materiaRepository = materiaRepository;
        this.bloqueRepository = bloqueRepository;
        this.planRepository = planRepository;
        this.sesionRepository = sesionRepository;
        this.actividadRepository = actividadRepository;
        this.registroRepository = registroRepository;
        this.reloj = reloj;
        this.motor = new MotorPlanificacion(configuracion);
        this.cumplidoMaxSesionMin = configuracion.cumplidoMaxSesionMin();
        this.congelamientoHoras = configuracion.congelamientoHoras();
        this.transaccion = new TransactionTemplate(gestorTransacciones);
        this.entityManager = entityManager;
    }

    // ---- CU-03 ------------------------------------------------------------

    // Calcula el cronograma propuesto, sin guardar nada.
    public PropuestaPlanResponse generar(Integer usuarioId, PlanRequest request) {
        Pedido pedido = interpretarPedido(usuarioId, request);

        ResultadoMotor resultado = calcular(usuarioId, pedido, ZonaHoraria.ahoraLocal(reloj), List.of(), 0).resultado();
        validarHayActividades(resultado);

        Catalogo catalogo = catalogo(usuarioId);
        List<ActividadResponse> actividades = resultado.sesiones().stream()
            .map(sesion -> catalogo.respuesta(sesion))
            .toList();
        LocalDate fechaFin = fechaFinDelPlan(pedido.tipo(), resultado);

        return new PropuestaPlanResponse(
            pedido.tipo().name(), alcanceDe(pedido.selecciones()).name(), resultado.fechaInicio(), fechaFin,
            horasPorDia(resultado.totalMinutos(), resultado.fechaInicio(), fechaFin),
            horasPorSemana(resultado.totalMinutos(), resultado.fechaInicio(), fechaFin),
            descripcionDeLaSeleccion(pedido.selecciones(), catalogo), actividades, sobrecargas(resultado),
            informe(resultado), resultado.avisos(), metasSemanales(resultado, catalogo)
        );
    }

    // Activa el plan: el que estaba activo pasa a REEMPLAZADO y se guarda uno nuevo.
    public PlanResponse confirmar(Integer usuarioId, PlanRequest request) {
        Pedido pedido = interpretarPedido(usuarioId, request);
        PlanEstudio anterior = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO).orElse(null);
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);

        ResultadoMotor resultado = calcular(usuarioId, pedido, ahora, List.of(), 0).resultado();
        validarHayActividades(resultado);

        if (anterior != null) {
            anterior.setEstado(EstadoPlan.REEMPLAZADO);
            // Se guarda ya mismo: la base solo admite un plan ACTIVO por usuario.
            planRepository.saveAndFlush(anterior);
        }

        // La fecha de fin definitiva se calcula despues, con las actividades; en un plan por
        // aprendizaje es el fin del periodo que se pidio.
        LocalDate fechaFin = fechaFinDelPlan(pedido.tipo(), resultado);
        PlanEstudio plan;
        if (pedido.selecciones() == null) {
            plan = new PlanEstudio(usuarioId, pedido.tipo(), LocalDateTime.now(reloj), resultado.fechaInicio(), fechaFin);
        } else {
            plan = PlanEstudio.personalizado(usuarioId, pedido.tipo(), LocalDateTime.now(reloj), resultado.fechaInicio(), fechaFin);
            pedido.selecciones().forEach(plan::agregarUnidad);
        }
        plan.setTopes(pedido.topeHorasDiarias(), pedido.topeHorasSemanales());
        for (SesionPlanificada sesion : resultado.sesiones()) {
            plan.agregarActividad(aActividad(sesion));
        }
        actualizarFechaFinYObjetivos(plan);
        return aRespuesta(planRepository.save(plan), catalogo(usuarioId));
    }

    public PlanResponse obtenerActivo(Integer usuarioId) {
        PlanEstudio plan = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO)
            .orElseThrow(PlanNoEncontradoException::new);
        return aRespuesta(plan, catalogo(usuarioId));
    }

    // ---- CU-04 ------------------------------------------------------------

    // Registra el evento y propone el nuevo cronograma restante, sin cambiar el plan.
    // Si el evento es una sesion no cumplida, esa actividad queda marcada
    // NO_CUMPLIDA ya mismo: el desvio queda registrado aunque despues el
    // estudiante rechace la propuesta (flujo alternativo A) y aunque el recalculo falle.
    //
    // Por eso este metodo no corre dentro de una transaccion (NOT_SUPPORTED): la marca se confirma
    // en su propia transaccion, antes del recalculo, y el recalculo va en otra. Si el recalculo lanza
    // una excepcion (por ejemplo, falta disponibilidad) solo se revierte el recalculo, que no escribe nada.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ReplanificacionResponse proponerReplanificacion(Integer usuarioId, EventoPlanRequest request) {
        Evento evento = interpretarEvento(request.tipo());

        if (evento == Evento.SESION_NO_CUMPLIDA) {
            transaccion.executeWithoutResult(estado -> {
                PlanEstudio plan = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO)
                    .orElseThrow(PlanNoEncontradoException::new);
                marcarNoCumplida(plan, request.actividadId());
            });
        }

        return transaccion.execute(estado -> {
            PlanEstudio plan = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO)
                .orElseThrow(PlanNoEncontradoException::new);
            Replanificacion replan = recalcular(usuarioId, plan);
            Catalogo catalogo = catalogo(usuarioId);
            return new ReplanificacionResponse(
                plan.getId(),
                plan.getTipo().name(),
                replan.resultado().sesiones().stream().map(s -> catalogo.respuesta(s)).toList(),
                replan.cambios().agregadas().stream().map(s -> catalogo.respuesta(s)).toList(),
                replan.cambios().eliminadas().stream().map(s -> catalogo.respuesta(s)).toList(),
                replan.cambios().sinCambios(),
                sobrecargas(replan.resultado()),
                informe(replan.resultado()),
                replan.resultado().avisos()
            );
        });
    }

    // Aplica la replanificacion al plan vigente (la pidio el estudiante) y devuelve lo que
    // realmente quedo aplicado. Ver aplicar() para el detalle.
    public PlanResponse actualizar(Integer usuarioId, Integer planId) {
        return actualizar(usuarioId, planId, OrigenReplanificacion.MANUAL, MotivoReplanificacion.SOLICITUD_USUARIO);
    }

    // Igual que el anterior, con el origen (manual, asistente) y el motivo que quedan en el historial.
    // El plan se busca con bloqueo optimista: si otra modificacion del mismo plan se confirma antes,
    // esta falla con un conflicto de version en lugar de duplicar actividades.
    public PlanResponse actualizar(Integer usuarioId, Integer planId, OrigenReplanificacion origen, MotivoReplanificacion motivo) {
        PlanEstudio plan = planRepository.buscarParaModificar(planId, usuarioId, EstadoPlan.ACTIVO)
            .orElseThrow(PlanNoEncontradoException::new);
        Replanificacion replan = recalcular(usuarioId, plan);
        aplicar(plan, replan, origen, motivo, null);
        return aRespuesta(planRepository.save(plan), catalogo(usuarioId));
    }

    // Aplica una replanificacion ya calculada al plan:
    //  - lo pendiente que ya paso queda NO_CUMPLIDA (no puede quedar vencido),
    //  - las actividades futuras que cambian pasan a REPROGRAMADA,
    //  - las nuevas se agregan como PENDIENTE,
    //  - si cambio algo (hay agregadas o quitadas) queda una fila en el historial y las nuevas
    //    llevan su id; si el plan queda igual no se guarda nada en el historial.
    // Toda actividad que cambia de estado guarda la fecha del cambio. Devuelve la fila del
    // historial, o null si no hubo cambios. Lo usan actualizar y la replanificacion automatica.
    RegistroReplanificacion aplicar(PlanEstudio plan, Replanificacion replan, OrigenReplanificacion origen,
                                    MotivoReplanificacion motivo, String detalle) {
        LocalDateTime ahoraUtc = ZonaHoraria.aUtc(replan.ahora());
        // Aunque solo cambien actividades hijas, la version del plan tiene que subir: asi dos modificaciones
        // simultaneas no se pisan. Se pide aca (y no solo con la consulta bloqueante de actualizar) porque en
        // la replanificacion automatica el plan ya estaba cargado y la consulta no registraria el incremento.
        entityManager.lock(plan, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
        for (ActividadPlanificada actividad : plan.getActividades()) {
            boolean vencida = actividad.getEstado() == EstadoActividad.PENDIENTE
                && !ZonaHoraria.aLocal(actividad.getFechaFin()).isAfter(replan.ahora());
            if (vencida) {
                actividad.setEstado(EstadoActividad.NO_CUMPLIDA, ahoraUtc);
            }
        }
        for (SesionPlanificada eliminada : replan.cambios().eliminadas()) {
            replan.actividadPorSesion().get(eliminada).setEstado(EstadoActividad.REPROGRAMADA, ahoraUtc);
        }
        RegistroReplanificacion registro = null;
        if (!replan.cambios().agregadas().isEmpty() || !replan.cambios().eliminadas().isEmpty()) {
            registro = new RegistroReplanificacion(plan, ahoraUtc, origen, motivo, detalle,
                replan.cambios().agregadas().size(), replan.cambios().eliminadas().size(), replan.cambios().sinCambios(),
                !sobrecargas(replan.resultado()).isEmpty());
            registroRepository.save(registro);
        }
        for (SesionPlanificada agregada : replan.cambios().agregadas()) {
            ActividadPlanificada nueva = aActividad(agregada);
            if (registro != null) {
                nueva.setReplanificacionId(registro.getId());
            }
            plan.agregarActividad(nueva);
        }
        // Evaluacion objetivo que paso a la siguiente: el plan guardado queda coherente.
        for (PlanUnidad seleccion : plan.getUnidades()) {
            Integer nueva = replan.evaluacionNuevaPorUnidad().get(seleccion.getUnidadId());
            if (nueva != null) {
                seleccion.setEvaluacionId(nueva);
            }
        }
        actualizarFechaFinYObjetivos(plan);
        return registro;
    }

    // Elimina el plan activo: borrado logico. El plan pasa a DESCARTADO con su fecha de cierre; sus
    // sesiones de estudio y sus actividades se conservan (el dashboard cuenta lo cumplido, lo no
    // cumplido y lo reprogramado, e ignora las PENDIENTE de un plan que ya no esta activo).
    public void eliminar(Integer usuarioId, Integer planId) {
        PlanEstudio plan = planRepository.buscarParaModificar(planId, usuarioId, EstadoPlan.ACTIVO).orElse(null);
        if (plan == null) {
            PlanEstudio existente = planRepository.findByIdAndUsuarioId(planId, usuarioId).orElseThrow(PlanNoEncontradoException::new);
            throw new SolicitudPlanInvalidaException("El plan no esta activo (estado " + existente.getEstado() + "): solo se puede eliminar el plan activo");
        }
        plan.cerrar(EstadoPlan.DESCARTADO, ZonaHoraria.aUtc(ZonaHoraria.ahoraLocal(reloj)));
        planRepository.save(plan);
    }

    // Lo que paso al replanificar automaticamente: se aplico (con cuantas actividades), no se aplico
    // porque la propuesta tiene sobrecarga (con el faltante), o no habia nada que cambiar.
    public record ResultadoAutomatico(Tipo tipo, int agregadas, int quitadas, int faltanteMinutos) {

        public enum Tipo {
            APLICADA,
            SOBRECARGA,
            SIN_CAMBIOS
        }

        public static ResultadoAutomatico aplicada(int agregadas, int quitadas) {
            return new ResultadoAutomatico(Tipo.APLICADA, agregadas, quitadas, 0);
        }

        public static ResultadoAutomatico sobrecarga(int faltanteMinutos) {
            return new ResultadoAutomatico(Tipo.SOBRECARGA, 0, 0, faltanteMinutos);
        }

        public static ResultadoAutomatico sinCambios() {
            return new ResultadoAutomatico(Tipo.SIN_CAMBIOS, 0, 0, 0);
        }
    }

    // Replanificacion automatica (sin confirmacion del estudiante): calcula la propuesta con el mismo
    // recalcular de siempre (congelamiento y sesiones reales incluidos) y
    //  - si tiene sobrecarga, NO la aplica (solo se avisa: un plan que no alcanza no se impone),
    //  - si no cambia nada, no guarda nada ni historial,
    //  - si hay cambios, los aplica con el mismo codigo que actualizar (aplicar) con origen
    //    AUTOMATICA y motivo DESVIO. "detalle" es el texto legible que queda en el historial.
    // Se corre dentro de la transaccion de quien llama (ReplanificacionAutomaticaService).
    public ResultadoAutomatico replanificarAutomaticamente(Integer usuarioId, Integer planId, String detalle) {
        // Se busca sin bloqueo: el plan ya esta cargado en esta transaccion (lo uso el detector) y la
        // version sube con el lock() de aplicar, solo si hay cambios.
        PlanEstudio plan = planRepository.findByIdAndUsuarioIdAndEstado(planId, usuarioId, EstadoPlan.ACTIVO)
            .orElseThrow(PlanNoEncontradoException::new);
        Replanificacion replan = recalcular(usuarioId, plan);

        List<SobrecargaResponse> sobrecargas = sobrecargas(replan.resultado());
        if (!sobrecargas.isEmpty()) {
            return ResultadoAutomatico.sobrecarga(sobrecargas.stream().mapToInt(SobrecargaResponse::faltanteMinutos).sum());
        }
        int agregadas = replan.cambios().agregadas().size();
        int quitadas = replan.cambios().eliminadas().size();
        if (agregadas == 0 && quitadas == 0) {
            return ResultadoAutomatico.sinCambios();
        }
        aplicar(plan, replan, OrigenReplanificacion.AUTOMATICA, MotivoReplanificacion.DESVIO, detalle);
        planRepository.save(plan);
        return ResultadoAutomatico.aplicada(agregadas, quitadas);
    }

    // Informe de viabilidad del plan vigente (Fase C, pantalla "Progreso del plan"): el mismo calculo que
    // una replanificacion (horas necesarias, disponibles y faltante por evaluacion o materia), pero SOLO
    // LECTURA: no guarda nada, no toca el plan ni emite alertas. Devuelve null si el plan no esta ACTIVO y
    // una lista vacia si no hay informacion suficiente para calcularlo (por ejemplo, sin disponibilidad).
    @Transactional(readOnly = true)
    public List<InformeObjetivoResponse> viabilidad(Integer usuarioId, Integer planId) {
        PlanEstudio plan = planRepository.findByIdAndUsuarioId(planId, usuarioId).orElseThrow(PlanNoEncontradoException::new);
        if (plan.getEstado() != EstadoPlan.ACTIVO) {
            return null;
        }
        try {
            return informe(recalcular(usuarioId, plan).resultado());
        } catch (InformacionInsuficienteException e) {
            return List.of();
        }
    }

    // Historial de replanificaciones de un plan del usuario (cualquier estado), la mas reciente primero.
    @Transactional(readOnly = true)
    public List<ReplanificacionHistorialResponse> listarReplanificaciones(Integer usuarioId, Integer planId) {
        PlanEstudio plan = planRepository.findByIdAndUsuarioId(planId, usuarioId).orElseThrow(PlanNoEncontradoException::new);
        return registroRepository.findByPlanIdOrderByFechaDesc(plan.getId()).stream()
            .map(r -> new ReplanificacionHistorialResponse(r.getId(), ZonaHoraria.aLocal(r.getFecha()), r.getOrigen().name(),
                r.getMotivo().name(), r.getDetalle(), r.getCantAgregadas(), r.getCantQuitadas(), r.getCantSinCambios(), r.isHaySobrecarga()))
            .toList();
    }

    // ---- Armado de la entrada del motor ----------------------------------

    // Junta los datos del usuario, valida que haya informacion minima (CU-03 E2)
    // y llama al motor. Lo ya estudiado de cada unidad sale de las sesiones reales del
    // estudiante (no del plan), asi que no se pierde al cambiar de plan.
    // Al replanificar, "sesionesFijas" son las actividades congeladas (ver recalcular) y el motor
    // planifica el resto desde ahora + congelamientoMinutos; al generar son una lista vacia y 0.
    // "pedido" trae el tipo, las fechas, los topes y lo que eligio el estudiante en un plan
    // personalizado (selecciones null = plan automatico: todas las materias en curso).
    private Calculo calcular(
        Integer usuarioId, Pedido pedido, LocalDateTime ahora, List<SesionPlanificada> sesionesFijas, int congelamientoMinutos
    ) {
        TipoPlan tipo = pedido.tipo();
        List<PlanUnidad> selecciones = pedido.selecciones();
        List<Materia> materias = materiasEnCurso(usuarioId);
        List<BloqueDisponibilidad> bloques = bloqueRepository.findByUsuarioId(usuarioId);

        if (materias.isEmpty()) {
            throw new InformacionInsuficienteException(
                "No tenes materias en curso. Carga al menos una materia, con sus unidades y evaluaciones, para generar el plan.");
        }
        if (bloques.stream().noneMatch(BloqueDisponibilidad::isEsDisponible)) {
            throw new InformacionInsuficienteException(
                "No tenes disponibilidad horaria cargada. Define tu semana tipo para generar el plan.");
        }

        // Lo cumplido en cualquier plan del estudiante (no solo en el vigente).
        List<ActividadPlanificada> cumplidas = actividadRepository.findByPlanUsuarioIdAndEstado(usuarioId, EstadoActividad.CUMPLIDA);
        EstudioReal estudio = estudioRealPorUnidad(materias, cumplidas);
        Map<Integer, Integer> repasosHechosPorUnidad = repasosHechosPorUnidad(cumplidas);

        // Plan personalizado: las materias y los temas que se eligieron.
        Set<Integer> unidadesElegidas = new HashSet<>();
        Map<Integer, Integer> evaluacionPorUnidad = new HashMap<>();
        if (selecciones != null) {
            for (PlanUnidad seleccion : selecciones) {
                unidadesElegidas.add(seleccion.getUnidadId());
                evaluacionPorUnidad.put(seleccion.getUnidadId(), seleccion.getEvaluacionId());
            }
        }

        List<MateriaEntrada> materiasEntrada = new ArrayList<>();
        List<String> avisosDelServicio = new ArrayList<>();
        Map<Integer, Integer> evaluacionNuevaPorUnidad = new HashMap<>();
        for (Materia materia : materias) {
            List<UnidadEntrada> unidades = new ArrayList<>();
            Integer evaluacionObjetivo = null; // la que se eligio para la materia (null = la proxima)
            List<Integer> unidadesIncluidas = new ArrayList<>();
            for (Unidad unidad : materia.getUnidades()) {
                if (selecciones != null && !unidadesElegidas.contains(unidad.getId())) {
                    continue; // plan personalizado: este tema no se eligio
                }
                unidadesIncluidas.add(unidad.getId());
                unidades.add(new UnidadEntrada(
                    unidad.getId(), unidad.getNombre(), unidad.getProgreso(),
                    estudio.minutos().getOrDefault(unidad.getId(), 0),
                    unidad.getHorasEstimadas() == null ? null : unidad.getHorasEstimadas().doubleValue(),
                    estudio.ultimo().get(unidad.getId()),
                    repasosHechosPorUnidad.getOrDefault(unidad.getId(), 0)
                ));
                if (evaluacionPorUnidad.get(unidad.getId()) != null) {
                    evaluacionObjetivo = evaluacionPorUnidad.get(unidad.getId());
                }
            }
            // Plan personalizado por examen: si la evaluacion objetivo guardada ya no es futura o ya tiene
            // nota, se pasa a la siguiente evaluacion futura de la materia (la misma regla del plan
            // automatico) y se avisa. Sin otra evaluacion futura, la materia queda afuera como siempre.
            if (selecciones != null && tipo == TipoPlan.POR_EXAMEN && evaluacionObjetivo != null) {
                Integer nueva = evaluacionObjetivoVigente(materia, evaluacionObjetivo, ahora.toLocalDate(), avisosDelServicio);
                if (nueva != null && !nueva.equals(evaluacionObjetivo)) {
                    evaluacionObjetivo = nueva;
                    unidadesIncluidas.forEach(id -> evaluacionNuevaPorUnidad.put(id, nueva));
                }
            }
            // Plan personalizado: si de esta materia no se eligio ningun tema (o los
            // elegidos ya no existen), no se planifica. Sin esta salida el motor la
            // trataria como una materia sin unidades.
            if (selecciones != null && unidades.isEmpty()) {
                continue;
            }
            // Solo cuentan las evaluaciones que todavia no se rindieron (sin nota).
            List<EvaluacionEntrada> evaluaciones = materia.getEvaluaciones().stream()
                .filter(evaluacion -> evaluacion.getNota() == null)
                .map(evaluacion -> new EvaluacionEntrada(
                    evaluacion.getId(), evaluacion.getTitulo(), evaluacion.getFecha(),
                    evaluacion.getPeso() == null ? null : evaluacion.getPeso().intValue()
                ))
                .toList();
            Integer dificultad = materia.getDificultad() == null ? null : materia.getDificultad().intValue();
            materiasEntrada.add(new MateriaEntrada(
                materia.getId(), materia.getNombre(), dificultad, unidades, evaluaciones, evaluacionObjetivo
            ));
        }

        List<BloqueEntrada> bloquesEntrada = bloques.stream()
            .map(bloque -> new BloqueEntrada(
                bloque.isRecurrente(),
                bloque.getDiaSemana() == null ? null : bloque.getDiaSemana().intValue(),
                bloque.getFecha(), bloque.getHoraInicio(), bloque.getHoraFin(), bloque.isEsDisponible()
            ))
            .toList();

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(
            ahora, tipo, pedido.fechaInicio(), pedido.fechaFin(),
            aMinutos(pedido.topeHorasDiarias()), aMinutos(pedido.topeHorasSemanales()),
            materiasEntrada, bloquesEntrada, congelamientoMinutos, sesionesFijas
        ));
        if (!avisosDelServicio.isEmpty()) {
            List<String> avisos = new ArrayList<>(avisosDelServicio);
            avisos.addAll(resultado.avisos());
            resultado = new ResultadoMotor(resultado.fechaInicio(), resultado.fechaFin(), resultado.sesiones(),
                resultado.sobrecargas(), resultado.informe(), avisos, resultado.metasSemanales());
        }
        return new Calculo(resultado, evaluacionNuevaPorUnidad);
    }

    // La evaluacion objetivo de una materia de un plan personalizado: la guardada si sigue siendo
    // futura y sin nota; si no, la proxima evaluacion futura (con un aviso). null si no hay ninguna.
    private Integer evaluacionObjetivoVigente(Materia materia, Integer guardada, LocalDate hoy, List<String> avisos) {
        Evaluacion actual = materia.getEvaluaciones().stream().filter(e -> guardada.equals(e.getId())).findFirst().orElse(null);
        if (actual != null && actual.getNota() == null && actual.getFecha().isAfter(hoy)) {
            return guardada;
        }
        Integer siguiente = proximaEvaluacionId(materia, hoy);
        if (siguiente != null && actual != null) {
            String titulo = materia.getEvaluaciones().stream().filter(e -> siguiente.equals(e.getId()))
                .findFirst().get().getTitulo();
            avisos.add("Se cambió la evaluación objetivo de " + materia.getNombre() + " de " + actual.getTitulo() + " a " + titulo);
        }
        return siguiente;
    }

    // Lo estudiado de verdad de cada unidad: minutos y fecha del ultimo estudio (hora local).
    private record EstudioReal(Map<Integer, Integer> minutos, Map<Integer, LocalDateTime> ultimo) {
    }

    // Minutos reales de estudio de cada unidad, desde las sesiones cerradas (FINALIZADA, y
    // INTERRUMPIDA con su tiempo parcial: duracion_minutos se calcula con el reloj del servidor al
    // cerrar). Cada sesion cuenta como maximo cumplido-max-sesion-min. La unidad de la sesion es la
    // suya o, si no tiene, la de su actividad. Una sesion de una actividad REPASO no cuenta como
    // estudio, y una sesion sin unidad no descuenta nada.
    // El ultimo estudio de la unidad es el fin de su ultima sesion de estudio o de su ultima
    // actividad ESTUDIO cumplida (en cualquier plan del estudiante), la mas reciente de las dos.
    private EstudioReal estudioRealPorUnidad(List<Materia> materias, List<ActividadPlanificada> cumplidas) {
        Map<Integer, Integer> minutos = new HashMap<>();
        Map<Integer, LocalDateTime> ultimo = new HashMap<>();
        for (ActividadPlanificada actividad : cumplidas) {
            if (actividad.getTipo() == TipoActividad.ESTUDIO && actividad.getUnidadId() != null) {
                ultimo.merge(actividad.getUnidadId(), ZonaHoraria.aLocal(actividad.getFechaFin()), (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        if (materias.isEmpty()) {
            return new EstudioReal(minutos, ultimo);
        }
        List<SesionEstudio> sesiones = sesionRepository.findByMateriaIdInAndEstadoIn(
            materias.stream().map(Materia::getId).toList(), List.of(EstadoSesion.FINALIZADA, EstadoSesion.INTERRUMPIDA));
        Set<Integer> actividadIds = new HashSet<>();
        sesiones.forEach(sesion -> {
            if (sesion.getActividadId() != null) {
                actividadIds.add(sesion.getActividadId());
            }
        });
        Map<Integer, ActividadPlanificada> actividades = new HashMap<>();
        if (!actividadIds.isEmpty()) {
            actividadRepository.findAllById(actividadIds).forEach(a -> actividades.put(a.getId(), a));
        }
        for (SesionEstudio sesion : sesiones) {
            if (sesion.getDuracionMinutos() == null || sesion.getDuracionMinutos() <= 0) {
                continue;
            }
            ActividadPlanificada actividad = actividades.get(sesion.getActividadId());
            if (actividad != null && actividad.getTipo() == TipoActividad.REPASO) {
                continue;
            }
            Integer unidadId = sesion.getUnidadId() != null ? sesion.getUnidadId()
                : actividad != null ? actividad.getUnidadId() : null;
            if (unidadId != null) {
                minutos.merge(unidadId, Math.min(sesion.getDuracionMinutos(), cumplidoMaxSesionMin), Integer::sum);
                if (sesion.getFechaFin() != null) {
                    ultimo.merge(unidadId, ZonaHoraria.aLocal(sesion.getFechaFin()), (a, b) -> a.isAfter(b) ? a : b);
                }
            }
        }
        return new EstudioReal(minutos, ultimo);
    }

    // Repasos ya cumplidos de cada unidad (en cualquier plan del estudiante): no se repiten.
    private Map<Integer, Integer> repasosHechosPorUnidad(List<ActividadPlanificada> cumplidas) {
        Map<Integer, Integer> hechos = new HashMap<>();
        for (ActividadPlanificada actividad : cumplidas) {
            if (actividad.getTipo() == TipoActividad.REPASO && actividad.getUnidadId() != null) {
                hechos.merge(actividad.getUnidadId(), 1, Integer::sum);
            }
        }
        return hechos;
    }

    // CU-03 E2: si no hay nada que planificar (ni siquiera con sobrecarga) falta informacion.
    private void validarHayActividades(ResultadoMotor resultado) {
        if (resultado.sesiones().isEmpty() && resultado.sobrecargas().isEmpty()) {
            String detalle = resultado.avisos().isEmpty() ? "" : " " + String.join(" ", resultado.avisos());
            throw new InformacionInsuficienteException(
                "No hay nada para planificar: carga evaluaciones futuras y unidades con progreso menor a 100 en tus materias en curso." + detalle);
        }
    }

    // Recalcula lo que queda del plan activo desde ahora y lo compara con
    // las actividades pendientes que todavia no terminaron.
    private Replanificacion recalcular(Integer usuarioId, PlanEstudio plan) {
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);

        // Ventana de congelamiento: una pendiente que ya empezo (y no termino) o que empieza dentro de
        // las proximas horas no se mueve. El motor la recibe como sesion fija y la devuelve igual,
        // asi que el comparador la cuenta como "sin cambios".
        LocalDateTime finDeLaVentana = ahora.plusHours(congelamientoHoras);
        List<SesionPlanificada> anteriores = new ArrayList<>();
        List<SesionPlanificada> congeladas = new ArrayList<>();
        Map<SesionPlanificada, ActividadPlanificada> actividadPorSesion = new IdentityHashMap<>();
        for (ActividadPlanificada actividad : plan.getActividades()) {
            boolean pendienteVigente = actividad.getEstado() == EstadoActividad.PENDIENTE
                && ZonaHoraria.aLocal(actividad.getFechaFin()).isAfter(ahora);
            if (pendienteVigente) {
                SesionPlanificada sesion = aSesion(actividad);
                anteriores.add(sesion);
                actividadPorSesion.put(sesion, actividad);
                if (sesion.inicio().isBefore(finDeLaVentana)) {
                    congeladas.add(sesion);
                }
            }
        }

        // Un plan personalizado se recalcula con lo mismo que el estudiante eligio al armarlo.
        Calculo calculo = calcular(usuarioId, Pedido.de(plan), ahora, congeladas, congelamientoHoras * 60);
        ComparadorPlanes.Comparacion cambios = ComparadorPlanes.comparar(anteriores, calculo.resultado().sesiones());
        return new Replanificacion(plan, ahora, calculo.resultado(), cambios, actividadPorSesion, calculo.evaluacionNuevaPorUnidad());
    }

    private void marcarNoCumplida(PlanEstudio plan, Integer actividadId) {
        if (actividadId == null) {
            throw new SolicitudPlanInvalidaException("Indica la actividad que no se cumplio");
        }
        ActividadPlanificada actividad = plan.getActividades().stream()
            .filter(a -> actividadId.equals(a.getId()))
            .findFirst()
            .orElseThrow(() -> new ActividadNoEncontradaException(actividadId));
        // Repetir el aviso sobre una actividad ya marcada no es un error.
        if (actividad.getEstado() != EstadoActividad.PENDIENTE && actividad.getEstado() != EstadoActividad.NO_CUMPLIDA) {
            throw new SolicitudPlanInvalidaException("La actividad ya esta " + actividad.getEstado() + " y no se puede marcar como no cumplida");
        }
        actividad.setEstado(EstadoActividad.NO_CUMPLIDA, ZonaHoraria.aUtc(ZonaHoraria.ahoraLocal(reloj)));
    }

    // ---- Conversiones y calculos chicos ----------------------------------

    // Materias que se pueden planificar: en curso y no archivadas.
    private List<Materia> materiasEnCurso(Integer usuarioId) {
        return materiaRepository.findByUsuarioIdAndArchivada(usuarioId, false).stream()
            .filter(materia -> materia.getEstado() == EstadoMateria.CURSANDO)
            .toList();
    }

    // Valida el pedido y lo convierte: tipo, alcance, fechas, topes de horas y, si es personalizado, la seleccion.
    private Pedido interpretarPedido(Integer usuarioId, PlanRequest request) {
        TipoPlan tipo = interpretarTipo(request.tipo());
        LocalDate hoy = ZonaHoraria.ahoraLocal(reloj).toLocalDate();

        LocalDate fechaInicio = request.fechaInicio();
        if (fechaInicio != null && fechaInicio.isBefore(hoy)) {
            throw new SolicitudPlanInvalidaException("La fecha de inicio no puede ser anterior a hoy");
        }
        // La fecha de fin solo importa en el plan por aprendizaje (el de examen termina con el examen).
        LocalDate fechaFin = tipo == TipoPlan.APRENDIZAJE ? request.fechaFin() : null;
        if (fechaFin != null && fechaFin.isBefore(fechaInicio != null ? fechaInicio : hoy)) {
            throw new SolicitudPlanInvalidaException("La fecha de fin no puede ser anterior a la de inicio");
        }

        String alcance = request.alcance() == null || request.alcance().isBlank() ? "AUTOMATICO" : request.alcance().trim().toUpperCase();
        List<PlanUnidad> selecciones;
        if (alcance.equals(AlcancePlan.AUTOMATICO.name())) {
            selecciones = null;
        } else if (alcance.equals(AlcancePlan.PERSONALIZADO.name())) {
            selecciones = armarSelecciones(usuarioId, tipo, request.materias());
        } else {
            throw new SolicitudPlanInvalidaException("Alcance de plan invalido: debe ser AUTOMATICO o PERSONALIZADO");
        }
        return new Pedido(tipo, selecciones, fechaInicio, fechaFin,
            request.objetivoHorasDiarias(), request.objetivoHorasSemanales());
    }

    // Plan personalizado: comprueba que las materias y los temas elegidos sean del
    // estudiante y esten en curso, y arma una fila por cada tema elegido.
    private List<PlanUnidad> armarSelecciones(Integer usuarioId, TipoPlan tipo, List<SeleccionMateriaRequest> pedidas) {
        if (pedidas == null || pedidas.isEmpty()) {
            throw new SolicitudPlanInvalidaException("Elegi al menos una materia para armar el plan");
        }
        List<Materia> enCurso = materiasEnCurso(usuarioId);
        LocalDate hoy = ZonaHoraria.ahoraLocal(reloj).toLocalDate();
        Set<Integer> yaElegidas = new HashSet<>();
        List<PlanUnidad> selecciones = new ArrayList<>();

        for (SeleccionMateriaRequest pedida : pedidas) {
            if (!yaElegidas.add(pedida.materiaId())) {
                throw new SolicitudPlanInvalidaException("La materia " + pedida.materiaId() + " esta repetida en el pedido");
            }
            Materia materia = enCurso.stream()
                .filter(m -> m.getId().equals(pedida.materiaId()))
                .findFirst()
                .orElseThrow(() -> new SolicitudPlanInvalidaException(
                    "La materia " + pedida.materiaId() + " no esta entre tus materias en curso"));

            // Un plan guarda sus unidades: una materia sin unidades cargadas no se puede incluir.
            if (materia.getUnidades().isEmpty()) {
                throw new SolicitudPlanInvalidaException(
                    "La materia " + materia.getNombre() + " no tiene unidades cargadas: cargalas para incluirla en el plan");
            }
            Integer evaluacionId = evaluacionObjetivo(materia, pedida.evaluacionId(), tipo, hoy);
            if (pedida.unidadIds() != null && pedida.unidadIds().isEmpty()) {
                throw new SolicitudPlanInvalidaException("Elegi al menos un tema de " + materia.getNombre());
            }
            List<Unidad> elegidas = new ArrayList<>();
            if (pedida.unidadIds() == null) {
                elegidas.addAll(materia.getUnidades()); // sin lista: entran todos los temas
            } else {
                for (Integer unidadId : new LinkedHashSet<>(pedida.unidadIds())) {
                    Unidad unidad = materia.getUnidades().stream()
                        .filter(u -> u.getId().equals(unidadId))
                        .findFirst()
                        .orElseThrow(() -> new SolicitudPlanInvalidaException(
                            "El tema " + unidadId + " no pertenece a la materia " + materia.getNombre()));
                    elegidas.add(unidad);
                }
            }
            for (Unidad unidad : elegidas) {
                selecciones.add(new PlanUnidad(unidad.getId(), evaluacionId));
            }
        }
        return selecciones;
    }

    // La evaluacion contra la que se planifica la materia. Por aprendizaje no hay (null). Por examen,
    // todas las unidades de la materia comparten la misma: la elegida, que tiene que ser de esa materia y
    // futura, o la proxima que tenga si no se eligio ninguna.
    private Integer evaluacionObjetivo(Materia materia, Integer elegida, TipoPlan tipo, LocalDate hoy) {
        if (elegida == null) {
            return tipo == TipoPlan.POR_EXAMEN ? proximaEvaluacionId(materia, hoy) : null;
        }
        Evaluacion evaluacion = materia.getEvaluaciones().stream()
            .filter(e -> e.getId().equals(elegida))
            .findFirst()
            .orElseThrow(() -> new SolicitudPlanInvalidaException(
                "La evaluación " + elegida + " no pertenece a la materia " + materia.getNombre()));
        if (tipo == TipoPlan.APRENDIZAJE) {
            return null;
        }
        if (evaluacion.getNota() != null || !evaluacion.getFecha().isAfter(hoy)) {
            throw new SolicitudPlanInvalidaException(
                "La evaluación " + evaluacion.getTitulo() + " de " + materia.getNombre() + " ya pasó: elegí una evaluación futura");
        }
        return evaluacion.getId();
    }

    // La evaluacion futura mas cercana de la materia que todavia no se rindio (null si no hay).
    private Integer proximaEvaluacionId(Materia materia, LocalDate hoy) {
        return materia.getEvaluaciones().stream()
            .filter(e -> e.getNota() == null && e.getFecha().isAfter(hoy))
            .min(Comparator.comparing(Evaluacion::getFecha))
            .map(Evaluacion::getId)
            .orElse(null);
    }

    private AlcancePlan alcanceDe(List<PlanUnidad> selecciones) {
        return selecciones == null ? AlcancePlan.AUTOMATICO : AlcancePlan.PERSONALIZADO;
    }

    // Que materias y temas incluye un plan personalizado, para mostrarlo. Vacio si es automatico.
    private List<SeleccionMateriaResponse> descripcionDeLaSeleccion(List<PlanUnidad> selecciones, Catalogo catalogo) {
        if (selecciones == null) {
            return List.of();
        }
        Map<Integer, SeleccionMateriaResponse> porMateria = new LinkedHashMap<>();
        for (PlanUnidad seleccion : selecciones) {
            Integer materiaId = catalogo.materiaDeUnidad.get(seleccion.getUnidadId());
            if (materiaId == null) {
                continue; // la unidad ya se elimino
            }
            porMateria.computeIfAbsent(
                materiaId,
                id -> new SeleccionMateriaResponse(id, catalogo.materias.get(id), new ArrayList<>())
            ).unidades().add(new SeleccionMateriaResponse.UnidadElegida(
                seleccion.getUnidadId(), catalogo.unidades.get(seleccion.getUnidadId())));
        }
        return List.copyOf(porMateria.values());
    }

    private TipoPlan interpretarTipo(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new SolicitudPlanInvalidaException("Indica el tipo de plan: POR_EXAMEN o APRENDIZAJE");
        }
        try {
            return TipoPlan.valueOf(texto.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new SolicitudPlanInvalidaException("Tipo de plan invalido: debe ser POR_EXAMEN o APRENDIZAJE");
        }
    }

    private Evento interpretarEvento(String texto) {
        try {
            return Evento.valueOf(texto.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new SolicitudPlanInvalidaException(
                "Tipo de evento invalido: debe ser SESION_NO_CUMPLIDA, CAMBIO_DISPONIBILIDAD o CAMBIO_EVALUACION");
        }
    }

    // De sesion del motor (hora local) a actividad para guardar (UTC).
    private ActividadPlanificada aActividad(SesionPlanificada sesion) {
        return new ActividadPlanificada(
            sesion.materiaId(), sesion.unidadId(), sesion.evaluacionId(),
            ZonaHoraria.aUtc(sesion.inicio()), ZonaHoraria.aUtc(sesion.fin()), (short) sesion.prioridad(),
            sesion.tipo(), sesion.motivo()
        );
    }

    // De actividad guardada (UTC) a sesion del motor (hora local), para comparar.
    private SesionPlanificada aSesion(ActividadPlanificada actividad) {
        return new SesionPlanificada(
            actividad.getMateriaId(), actividad.getUnidadId(), actividad.getEvaluacionId(),
            ZonaHoraria.aLocal(actividad.getFechaInicio()), ZonaHoraria.aLocal(actividad.getFechaFin()),
            actividad.getPrioridad() == null ? 0 : actividad.getPrioridad(),
            actividad.getTipo(), actividad.getMotivo()
        );
    }

    // La fecha de fin del plan es la de su ultima actividad vigente, y los
    // objetivos de horas se calculan sobre lo pendiente y lo cumplido.
    private void actualizarFechaFinYObjetivos(PlanEstudio plan) {
        LocalDate ultimaFecha = plan.getFechaInicio();
        long minutos = 0;
        for (ActividadPlanificada actividad : plan.getActividades()) {
            if (actividad.getEstado() != EstadoActividad.PENDIENTE && actividad.getEstado() != EstadoActividad.CUMPLIDA) {
                continue;
            }
            minutos += Duration.between(actividad.getFechaInicio(), actividad.getFechaFin()).toMinutes();
            LocalDate fecha = ZonaHoraria.aLocal(actividad.getFechaFin()).toLocalDate();
            if (fecha.isAfter(ultimaFecha)) {
                ultimaFecha = fecha;
            }
        }
        // En un plan por aprendizaje el fin es el del periodo pedido, aunque la ultima actividad caiga antes.
        if (plan.getTipo() == TipoPlan.APRENDIZAJE && plan.getFechaFin().isAfter(ultimaFecha)) {
            ultimaFecha = plan.getFechaFin();
        }
        plan.setFechaFin(ultimaFecha);
        plan.setObjetivos(
            horasPorDia(minutos, plan.getFechaInicio(), ultimaFecha),
            horasPorSemana(minutos, plan.getFechaInicio(), ultimaFecha)
        );
    }

    // Promedio de horas por dia entre las dos fechas (ambas inclusive).
    private BigDecimal horasPorDia(long minutos, LocalDate inicio, LocalDate fin) {
        long dias = ChronoUnit.DAYS.between(inicio, fin) + 1;
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60L * dias), 2, RoundingMode.HALF_UP);
    }

    // Lo mismo por semana. Se calcula desde los minutos (no desde el promedio
    // diario ya redondeado) para no arrastrar el error de redondeo.
    private BigDecimal horasPorSemana(long minutos, LocalDate inicio, LocalDate fin) {
        long dias = ChronoUnit.DAYS.between(inicio, fin) + 1;
        return BigDecimal.valueOf(minutos * 7).divide(BigDecimal.valueOf(60L * dias), 2, RoundingMode.HALF_UP);
    }

    // Fin del plan: el ultimo dia con actividades (por examen) o el fin del periodo (por aprendizaje).
    private LocalDate fechaFinDelPlan(TipoPlan tipo, ResultadoMotor resultado) {
        if (tipo == TipoPlan.APRENDIZAJE) {
            return resultado.fechaFin();
        }
        return resultado.sesiones().stream()
            .map(sesion -> sesion.fin().toLocalDate())
            .max(LocalDate::compareTo)
            .orElse(resultado.fechaInicio());
    }

    // Horas pedidas -> minutos para el motor (null = sin tope).
    private Integer aMinutos(BigDecimal horas) {
        return horas == null ? null : horas.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).intValue();
    }

    private BigDecimal aHoras(long minutos) {
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private List<InformeObjetivoResponse> informe(ResultadoMotor resultado) {
        return resultado.informe().stream()
            .map(i -> new InformeObjetivoResponse(
                i.materiaId(), i.materiaNombre(), i.evaluacionId(), i.evaluacionTitulo(), i.fechaEvaluacion(),
                aHoras(i.minutosNecesarios()), aHoras(i.minutosDisponibles()), aHoras(i.faltanteMinutos()), i.estado().name()))
            .toList();
    }

    private List<MetaSemanalResponse> metasSemanales(ResultadoMotor resultado, Catalogo catalogo) {
        return resultado.metasSemanales().stream()
            .map(m -> new MetaSemanalResponse(m.semana(), m.materiaId(), catalogo.materias.get(m.materiaId()), aHoras(m.minutos()),
                m.unidadIds().stream()
                    .map(id -> new SeleccionMateriaResponse.UnidadElegida(id, catalogo.unidades.get(id)))
                    .toList()))
            .toList();
    }

    // Metas semanales de un plan guardado por aprendizaje, segun sus actividades vigentes
    // (pendientes y cumplidas). Un plan por examen no tiene metas semanales.
    private List<MetaSemanalResponse> metasSemanales(PlanEstudio plan, Catalogo catalogo) {
        if (plan.getTipo() != TipoPlan.APRENDIZAJE) {
            return List.of();
        }
        Map<String, Long> minutos = new LinkedHashMap<>();
        Map<String, Set<Integer>> unidades = new HashMap<>();
        Map<String, LocalDate> semanas = new HashMap<>();
        Map<String, Integer> materias = new HashMap<>();
        for (ActividadPlanificada actividad : plan.getActividades()) {
            if (actividad.getEstado() != EstadoActividad.PENDIENTE && actividad.getEstado() != EstadoActividad.CUMPLIDA) {
                continue;
            }
            LocalDate semana = ZonaHoraria.aLocal(actividad.getFechaInicio()).toLocalDate().with(java.time.DayOfWeek.MONDAY);
            String clave = semana + "/" + actividad.getMateriaId();
            semanas.put(clave, semana);
            materias.put(clave, actividad.getMateriaId());
            minutos.merge(clave, Duration.between(actividad.getFechaInicio(), actividad.getFechaFin()).toMinutes(), Long::sum);
            Set<Integer> deLaSemana = unidades.computeIfAbsent(clave, k -> new LinkedHashSet<>());
            if (actividad.getTipo() == TipoActividad.ESTUDIO && actividad.getUnidadId() != null) {
                deLaSemana.add(actividad.getUnidadId());
            }
        }
        return minutos.entrySet().stream()
            .map(e -> new MetaSemanalResponse(semanas.get(e.getKey()), materias.get(e.getKey()),
                catalogo.materias.get(materias.get(e.getKey())), aHoras(e.getValue()),
                unidades.get(e.getKey()).stream()
                    .map(id -> new SeleccionMateriaResponse.UnidadElegida(id, catalogo.unidades.get(id)))
                    .toList()))
            .sorted(Comparator.comparing(MetaSemanalResponse::semana).thenComparing(MetaSemanalResponse::materiaId))
            .toList();
    }

    private List<SobrecargaResponse> sobrecargas(ResultadoMotor resultado) {
        return resultado.sobrecargas().stream()
            .map(s -> new SobrecargaResponse(s.evaluacionId(), s.titulo(), s.faltanteMinutos()))
            .toList();
    }

    private PlanResponse aRespuesta(PlanEstudio plan, Catalogo catalogo) {
        List<ActividadResponse> actividades = plan.getActividades().stream()
            .map(actividad -> catalogo.respuesta(actividad))
            .toList();
        List<PlanUnidad> selecciones = plan.getAlcance() == AlcancePlan.PERSONALIZADO ? plan.getUnidades() : null;
        return new PlanResponse(
            plan.getId(), plan.getTipo().name(), plan.getAlcance().name(), plan.getEstado().name(),
            ZonaHoraria.aLocal(plan.getFechaCreacion()), plan.getFechaInicio(), plan.getFechaFin(),
            plan.getObjetivoHorasDiarias(), plan.getObjetivoHorasSemanales(),
            plan.getTopeHorasDiarias(), plan.getTopeHorasSemanales(),
            descripcionDeLaSeleccion(selecciones, catalogo), metasSemanales(plan, catalogo), actividades,
            congelamientoHoras
        );
    }

    private Catalogo catalogo(Integer usuarioId) {
        return new Catalogo(materiaRepository.findByUsuarioId(usuarioId));
    }

    // Nombres de materias, unidades y evaluaciones del usuario, para armar
    // las respuestas con texto legible en vez de solo ids.
    private static class Catalogo {
        private final Map<Integer, String> materias = new HashMap<>();
        private final Map<Integer, String> unidades = new HashMap<>();
        private final Map<Integer, Integer> materiaDeUnidad = new HashMap<>();
        private final Map<Integer, String> evaluaciones = new HashMap<>();

        Catalogo(List<Materia> listaMaterias) {
            for (Materia materia : listaMaterias) {
                materias.put(materia.getId(), materia.getNombre());
                materia.getUnidades().forEach(u -> {
                    unidades.put(u.getId(), u.getNombre());
                    materiaDeUnidad.put(u.getId(), materia.getId());
                });
                materia.getEvaluaciones().forEach(e -> evaluaciones.put(e.getId(), e.getTitulo()));
            }
        }

        ActividadResponse respuesta(ActividadPlanificada actividad) {
            return armar(
                actividad.getId(), actividad.getMateriaId(), actividad.getUnidadId(), actividad.getEvaluacionId(),
                ZonaHoraria.aLocal(actividad.getFechaInicio()), ZonaHoraria.aLocal(actividad.getFechaFin()),
                actividad.getPrioridad() == null ? 0 : actividad.getPrioridad(), actividad.getEstado(),
                actividad.getTipo(), actividad.getMotivo(), actividad.getReplanificacionId()
            );
        }

        // Una sesion propuesta todavia no tiene id ni se cumplio: queda PENDIENTE.
        ActividadResponse respuesta(SesionPlanificada sesion) {
            return armar(
                null, sesion.materiaId(), sesion.unidadId(), sesion.evaluacionId(),
                sesion.inicio(), sesion.fin(), sesion.prioridad(), EstadoActividad.PENDIENTE,
                sesion.tipo(), sesion.motivo(), null
            );
        }

        private ActividadResponse armar(
            Integer id, Integer materiaId, Integer unidadId, Integer evaluacionId,
            LocalDateTime inicio, LocalDateTime fin, int prioridad, EstadoActividad estado,
            TipoActividad tipo, String motivo, Integer replanificacionId
        ) {
            return new ActividadResponse(
                id, materiaId, materias.get(materiaId), unidadId, unidadId == null ? null : unidades.get(unidadId),
                evaluacionId, evaluacionId == null ? null : evaluaciones.get(evaluacionId),
                inicio, fin, prioridad, estado.name(), tipo.name(), motivo, replanificacionId
            );
        }
    }
}
