package com.saap.estudio.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.model.Materia;
import com.saap.academico.repository.MateriaRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.estudio.dto.FinalizarSesionRequest;
import com.saap.estudio.dto.IniciarSesionRequest;
import com.saap.estudio.dto.ManualSesionRequest;
import com.saap.estudio.dto.SesionResponse;
import com.saap.estudio.dto.ValorarSesionRequest;
import com.saap.estudio.excepcion.SesionEnCursoException;
import com.saap.estudio.excepcion.SesionNoEncontradaException;
import com.saap.estudio.excepcion.SesionNoModificableException;
import com.saap.estudio.excepcion.SolicitudEstudioInvalidaException;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.ModoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.excepcion.ActividadNoEncontradaException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// CU-07: sesiones de estudio (modo estudio, pomodoro y registro manual).
// La tabla sesion_estudio no tiene usuario_id, asi que cada operacion
// verifica que la materia de la sesion sea del usuario autenticado.
//
// El cronometro corre en el servidor: al iniciar se guarda la hora de inicio
// y al finalizar se calcula la duracion con el reloj. Por eso una sesion
// sigue en curso aunque se recargue la pagina.
//
// La sesion se puede pausar: el tiempo en pausa no cuenta como estudio. Una sesion
// interrumpida se puede retomar dentro de la hora siguiente (por si se interrumpio sin querer).
@Service
@Transactional
public class SesionService {

    // Una sesion junto con su materia, ya verificada como del usuario.
    // Cuanto tiempo despues de interrumpir una sesion todavia se puede retomar.
    static final int MINUTOS_PARA_RETOMAR = 60;

    private record SesionDeUsuario(SesionEstudio sesion, Materia materia) {
    }

    private final SesionEstudioRepository sesionRepository;
    private final MateriaRepository materiaRepository;
    private final ActividadPlanificadaRepository actividadRepository;
    private final Clock reloj;

    public SesionService(
        SesionEstudioRepository sesionRepository,
        MateriaRepository materiaRepository,
        ActividadPlanificadaRepository actividadRepository,
        Clock reloj
    ) {
        this.sesionRepository = sesionRepository;
        this.materiaRepository = materiaRepository;
        this.actividadRepository = actividadRepository;
        this.reloj = reloj;
    }

    // Pasos 1 a 3: crea la sesion EN_CURSO. Si se indica una actividad
    // planificada, la materia se toma de ella.
    public SesionResponse iniciar(Integer usuarioId, IniciarSesionRequest request) {
        ModoSesion modo = interpretarModo(request.modo());
        List<Materia> materias = materiaRepository.findByUsuarioId(usuarioId);
        if (buscarEnCurso(materias).isPresent()) {
            throw new SesionEnCursoException();
        }

        Integer materiaId = request.materiaId();
        Integer unidadId = request.unidadId();
        if (request.actividadId() != null) {
            ActividadPlanificada actividad = actividadPendiente(usuarioId, request.actividadId(), materiaId);
            materiaId = actividad.getMateriaId();
            unidadId = actividad.getUnidadId(); // con una actividad, la unidad es la de la actividad
        }
        if (materiaId == null) {
            throw new SolicitudEstudioInvalidaException("Indica la materia o la actividad planificada");
        }
        Materia materia = buscarMateria(materias, materiaId);
        if (request.actividadId() == null) {
            validarUnidad(materia, unidadId);
        }

        SesionEstudio sesion = SesionEstudio.iniciar(
            materiaId, request.actividadId(), unidadId, modo, textoONulo(request.objetivo()), LocalDateTime.now(reloj)
        );
        return respuesta(sesionRepository.save(sesion), materia.getNombre());
    }

    // La actividad planificada que se quiere estudiar: tiene que ser del usuario, estar pendiente en el plan
    // vigente y, si se indico una materia, ser de esa materia.
    private ActividadPlanificada actividadPendiente(Integer usuarioId, Integer actividadId, Integer materiaId) {
        ActividadPlanificada actividad = actividadRepository
            .findByIdAndPlanUsuarioId(actividadId, usuarioId)
            .orElseThrow(() -> new ActividadNoEncontradaException(actividadId));
        boolean vigente = actividad.getPlan().getEstado() == EstadoPlan.ACTIVO
            && actividad.getEstado() == EstadoActividad.PENDIENTE;
        if (!vigente) {
            throw new SolicitudEstudioInvalidaException("La actividad ya no esta pendiente en el plan vigente");
        }
        if (materiaId != null && !materiaId.equals(actividad.getMateriaId())) {
            throw new SolicitudEstudioInvalidaException("La materia no coincide con la de la actividad planificada");
        }
        return actividad;
    }

    // Pasos 5: detiene el registro. Si se interrumpe, se guarda el tiempo
    // parcial (E1). Si se finaliza una sesion de una actividad planificada,
    // la actividad queda CUMPLIDA; si se interrumpe, sigue pendiente y el
    // estudiante puede pedir la replanificacion (CU-04).
    public SesionResponse finalizar(Integer usuarioId, Integer sesionId, FinalizarSesionRequest request) {
        SesionDeUsuario propia = sesionPropia(usuarioId, sesionId);
        SesionEstudio sesion = propia.sesion();
        if (sesion.getEstado() != EstadoSesion.EN_CURSO) {
            throw new SesionNoModificableException("La sesion ya estaba cerrada");
        }

        LocalDateTime fin = LocalDateTime.now(reloj);
        // Si estaba en pausa, la pausa termina ahora; el tiempo de estudio es el transcurrido menos las pausas.
        sesion.reanudar(fin);
        long minutosTotales = sesion.segundosActivos(fin) / 60;
        long minutosDescanso = 0;
        if (sesion.getModo() == ModoSesion.POMODORO) {
            int trabajo = valorONulo(request.pomodoroTrabajoMinutos(), CalculoPomodoro.TRABAJO_POR_DEFECTO);
            int descanso = valorONulo(request.pomodoroDescansoMinutos(), CalculoPomodoro.DESCANSO_POR_DEFECTO);
            // El pomodoro completo dura 4 bloques y 3 descansos: si se finaliza
            // mucho despues de terminarlo, la sesion termina cuando termino el pomodoro
            // (sumando las pausas que se hicieron, que no cuentan para el pomodoro).
            long maximo = CalculoPomodoro.minutosTotalesMaximos(trabajo, descanso);
            if (minutosTotales > maximo) {
                minutosTotales = maximo;
                fin = sesion.getFechaInicio().plusMinutes(maximo).plusSeconds(sesion.getSegundosPausados());
            }
            minutosDescanso = CalculoPomodoro.minutosDeDescanso(minutosTotales, trabajo, descanso);
        }

        boolean interrumpida = Boolean.TRUE.equals(request.interrumpida());
        sesion.cerrar(
            interrumpida ? EstadoSesion.INTERRUMPIDA : EstadoSesion.FINALIZADA,
            fin,
            (int) Math.max(0, minutosTotales - minutosDescanso)
        );

        if (!interrumpida && sesion.getActividadId() != null) {
            actividadRepository.findByIdAndPlanUsuarioId(sesion.getActividadId(), usuarioId)
                .filter(actividad -> actividad.getEstado() == EstadoActividad.PENDIENTE)
                .ifPresent(actividad -> actividad.setEstado(EstadoActividad.CUMPLIDA));
        }
        return respuesta(sesion, propia.materia().getNombre());
    }

    // Pausa el cronometro: desde ahora el tiempo no cuenta como estudio hasta reanudar.
    public SesionResponse pausar(Integer usuarioId, Integer sesionId) {
        SesionDeUsuario propia = sesionPropia(usuarioId, sesionId);
        SesionEstudio sesion = propia.sesion();
        if (sesion.getEstado() != EstadoSesion.EN_CURSO) {
            throw new SesionNoModificableException("La sesion ya estaba cerrada");
        }
        if (sesion.enPausa()) {
            throw new SesionNoModificableException("La sesion ya esta en pausa");
        }
        sesion.pausar(LocalDateTime.now(reloj));
        return respuesta(sesion, propia.materia().getNombre());
    }

    // Termina la pausa: el cronometro sigue desde donde quedo.
    public SesionResponse reanudar(Integer usuarioId, Integer sesionId) {
        SesionDeUsuario propia = sesionPropia(usuarioId, sesionId);
        SesionEstudio sesion = propia.sesion();
        if (sesion.getEstado() != EstadoSesion.EN_CURSO) {
            throw new SesionNoModificableException("La sesion ya estaba cerrada");
        }
        if (!sesion.enPausa()) {
            throw new SesionNoModificableException("La sesion no esta en pausa");
        }
        sesion.reanudar(LocalDateTime.now(reloj));
        return respuesta(sesion, propia.materia().getNombre());
    }

    // Vuelve atras una interrupcion: la sesion sigue en curso con el tiempo que ya habia estudiado.
    // Solo dentro de la hora siguiente y si no hay otra sesion en curso.
    public SesionResponse retomar(Integer usuarioId, Integer sesionId) {
        SesionDeUsuario propia = sesionPropia(usuarioId, sesionId);
        SesionEstudio sesion = propia.sesion();
        if (sesion.getEstado() != EstadoSesion.INTERRUMPIDA) {
            throw new SesionNoModificableException("Solo se puede retomar una sesion interrumpida");
        }
        LocalDateTime ahora = LocalDateTime.now(reloj);
        if (!sePuedeRetomar(sesion, ahora)) {
            throw new SesionNoModificableException("Paso mas de una hora desde que la interrumpiste, ya no se puede retomar");
        }
        if (buscarEnCurso(materiaRepository.findByUsuarioId(usuarioId)).isPresent()) {
            throw new SesionEnCursoException();
        }
        sesion.retomar(ahora);
        return respuesta(sesion, propia.materia().getNombre());
    }

    // Paso 6: valoracion de 1 a 5 y si cumplio el objetivo.
    public SesionResponse valorar(Integer usuarioId, Integer sesionId, ValorarSesionRequest request) {
        SesionDeUsuario propia = sesionPropia(usuarioId, sesionId);
        SesionEstudio sesion = propia.sesion();
        if (sesion.getEstado() == EstadoSesion.EN_CURSO) {
            throw new SesionNoModificableException("Finaliza la sesion antes de valorarla");
        }
        // "Cumplio el objetivo" solo tiene sentido si la sesion tenia un objetivo.
        Boolean cumplido = sesion.getObjetivo() == null ? null : request.objetivoCumplido();
        sesion.valorar(request.valoracion(), cumplido);
        return respuesta(sesion, propia.materia().getNombre());
    }

    // Flujo alternativo A: estudio externo, sin cronometro. La sesion se
    // guarda ya cerrada y valorada. Si se indica una actividad del plan (opcional), se toma su materia y su
    // unidad y la actividad queda cumplida, igual que al finalizar una sesion con cronometro.
    public SesionResponse registrarManual(Integer usuarioId, ManualSesionRequest request) {
        ActividadPlanificada actividad = null;
        Integer materiaId = request.materiaId();
        Integer unidadId = request.unidadId();
        if (request.actividadId() != null) {
            actividad = actividadPendiente(usuarioId, request.actividadId(), materiaId);
            materiaId = actividad.getMateriaId();
            unidadId = actividad.getUnidadId();
        }
        if (materiaId == null) {
            throw new SolicitudEstudioInvalidaException("Indica la materia o la actividad planificada");
        }
        Materia materia = buscarMateria(materiaRepository.findByUsuarioId(usuarioId), materiaId);
        if (actividad == null) {
            validarUnidad(materia, unidadId);
        }

        int duracion = request.duracionMinutos();
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        LocalDateTime inicio = request.fechaInicio() != null ? request.fechaInicio() : ahora.minusMinutes(duracion);
        LocalDateTime fin = inicio.plusMinutes(duracion);
        if (fin.isAfter(ahora.plusMinutes(1))) {
            throw new SolicitudEstudioInvalidaException("No se puede registrar estudio que termina en el futuro");
        }

        String objetivo = textoONulo(request.objetivo());
        SesionEstudio sesion = SesionEstudio.manual(
            materia.getId(), request.actividadId(), unidadId, ZonaHoraria.aUtc(inicio), ZonaHoraria.aUtc(fin), duracion,
            objetivo, objetivo == null ? null : request.objetivoCumplido(), request.valoracion()
        );
        if (actividad != null) {
            actividad.setEstado(EstadoActividad.CUMPLIDA);
        }
        return respuesta(sesionRepository.save(sesion), materia.getNombre());
    }

    // Historial del usuario, de la mas reciente a la mas antigua. Con
    // materiaId se filtra por una materia.
    @Transactional(readOnly = true)
    public List<SesionResponse> listar(Integer usuarioId, Integer materiaId) {
        List<Materia> materias = materiaRepository.findByUsuarioId(usuarioId);
        if (materiaId != null) {
            materias = List.of(buscarMateria(materias, materiaId));
        }
        if (materias.isEmpty()) {
            return List.of();
        }
        Map<Integer, String> nombres = nombresPorId(materias);
        return sesionRepository.findByMateriaIdInOrderByFechaInicioDesc(nombres.keySet()).stream()
            .map(sesion -> respuesta(sesion, nombres.get(sesion.getMateriaId())))
            .toList();
    }

    // La sesion con cronometro que sigue abierta, si hay una (para retomar
    // el cronometro al volver a abrir la pagina).
    @Transactional(readOnly = true)
    public Optional<SesionResponse> obtenerEnCurso(Integer usuarioId) {
        List<Materia> materias = materiaRepository.findByUsuarioId(usuarioId);
        Map<Integer, String> nombres = nombresPorId(materias);
        return buscarEnCurso(materias).map(sesion -> respuesta(sesion, nombres.get(sesion.getMateriaId())));
    }

    // ---- Ayudas -----------------------------------------------------------

    private Optional<SesionEstudio> buscarEnCurso(List<Materia> materias) {
        if (materias.isEmpty()) {
            return Optional.empty();
        }
        return sesionRepository.findFirstByMateriaIdInAndEstado(nombresPorId(materias).keySet(), EstadoSesion.EN_CURSO);
    }

    // La unidad es opcional; si viene, tiene que ser de la materia de la sesion (que ya es del usuario).
    private void validarUnidad(Materia materia, Integer unidadId) {
        if (unidadId != null && materia.getUnidades().stream().noneMatch(unidad -> unidadId.equals(unidad.getId()))) {
            throw new SolicitudEstudioInvalidaException("La unidad " + unidadId + " no pertenece a la materia " + materia.getNombre());
        }
    }

    private Materia buscarMateria(List<Materia> materias, Integer materiaId) {
        return materias.stream()
            .filter(materia -> materia.getId().equals(materiaId))
            .findFirst()
            .orElseThrow(() -> new MateriaNoEncontradaException(materiaId));
    }

    private SesionDeUsuario sesionPropia(Integer usuarioId, Integer sesionId) {
        SesionEstudio sesion = sesionRepository.findById(sesionId)
            .orElseThrow(() -> new SesionNoEncontradaException(sesionId));
        Materia materia = materiaRepository.findByIdAndUsuarioId(sesion.getMateriaId(), usuarioId)
            .orElseThrow(() -> new SesionNoEncontradaException(sesionId));
        return new SesionDeUsuario(sesion, materia);
    }

    private Map<Integer, String> nombresPorId(List<Materia> materias) {
        Map<Integer, String> nombres = new HashMap<>();
        materias.forEach(materia -> nombres.put(materia.getId(), materia.getNombre()));
        return nombres;
    }

    private ModoSesion interpretarModo(String texto) {
        try {
            ModoSesion modo = ModoSesion.valueOf(texto.trim().toUpperCase());
            if (modo != ModoSesion.MANUAL) {
                return modo;
            }
        } catch (IllegalArgumentException ex) {
            // se informa abajo, igual que el modo MANUAL
        }
        throw new SolicitudEstudioInvalidaException(
            "Modo invalido: debe ser ESTUDIO o POMODORO (el estudio manual se registra aparte)");
    }

    private String textoONulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }

    private boolean sePuedeRetomar(SesionEstudio sesion, LocalDateTime ahora) {
        return sesion.getEstado() == EstadoSesion.INTERRUMPIDA
            && sesion.getFechaFin() != null
            && Duration.between(sesion.getFechaFin(), ahora).toMinutes() < MINUTOS_PARA_RETOMAR;
    }

    private int valorONulo(Integer valor, int porDefecto) {
        return valor == null ? porDefecto : valor;
    }

    private SesionResponse respuesta(SesionEstudio sesion, String materiaNombre) {
        boolean enCurso = sesion.getEstado() == EstadoSesion.EN_CURSO;
        LocalDateTime ahora = LocalDateTime.now(reloj);
        Long segundos = enCurso ? sesion.segundosActivos(ahora) : null;
        return new SesionResponse(
            sesion.getId(),
            sesion.getMateriaId(),
            materiaNombre,
            sesion.getActividadId(),
            sesion.getModo().name(),
            sesion.getEstado().name(),
            ZonaHoraria.aLocal(sesion.getFechaInicio()),
            sesion.getFechaFin() == null ? null : ZonaHoraria.aLocal(sesion.getFechaFin()),
            sesion.getDuracionMinutos(),
            segundos,
            sesion.getObjetivo(),
            sesion.getObjetivoCumplido(),
            sesion.getValoracion(),
            sesion.enPausa(),
            sePuedeRetomar(sesion, ahora)
        );
    }
}
