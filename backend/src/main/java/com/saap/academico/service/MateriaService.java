package com.saap.academico.service;

import com.saap.academico.dto.EvaluacionRequest;
import com.saap.academico.dto.FechaEvaluacionRequest;
import com.saap.academico.dto.HorasUnidadRequest;
import com.saap.academico.dto.MateriaRequest;
import com.saap.academico.dto.MateriaResponse;
import com.saap.academico.dto.NotaEvaluacionRequest;
import com.saap.academico.dto.NuevaUnidadRequest;
import com.saap.academico.dto.NotaFinalRequest;
import com.saap.academico.dto.ProgresoUnidadRequest;
import com.saap.academico.dto.UnidadRequest;
import com.saap.academico.excepcion.EstadoFinalInvalidoException;
import com.saap.academico.excepcion.EvaluacionNoEncontradaException;
import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.excepcion.TipoEvaluacionInvalidoException;
import com.saap.academico.excepcion.UnidadNoEncontradaException;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Materia;
import com.saap.academico.model.TipoEvaluacion;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.material.service.MaterialService;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// CU-02 (parte de gestion academica): alta, consulta, edicion, archivado
// y cierre de materias. Cada operacion se filtra por el usuario
// autenticado (ver CLAUDE.md: "un estudiante nunca ve ni modifica datos
// de otro").
@Service
@Transactional
public class MateriaService {

    private final MateriaRepository materiaRepository;
    private final MaterialService materialService;
    private final ActividadPlanificadaRepository actividadRepository;

    public MateriaService(MateriaRepository materiaRepository, MaterialService materialService,
                          ActividadPlanificadaRepository actividadRepository) {
        this.materiaRepository = materiaRepository;
        this.materialService = materialService;
        this.actividadRepository = actividadRepository;
    }

    public MateriaResponse crear(Integer usuarioId, MateriaRequest request) {
        Materia materia = new Materia(usuarioId, request.nombre(), request.profesor(), request.dificultad(), request.periodo());

        if (request.unidades() != null) {
            for (UnidadRequest u : request.unidades()) {
                materia.agregarUnidad(new Unidad(u.nombre(), u.orden(), u.horasEstimadas()));
            }
        }
        if (request.evaluaciones() != null) {
            for (EvaluacionRequest e : request.evaluaciones()) {
                materia.agregarEvaluacion(new Evaluacion(convertirTipo(e.tipo()), e.titulo(), e.fecha(), e.peso()));
            }
        }

        return MateriaResponse.de(materiaRepository.save(materia));
    }

    public List<MateriaResponse> listar(Integer usuarioId, boolean incluirArchivadas) {
        List<Materia> materias = incluirArchivadas
            ? materiaRepository.findByUsuarioId(usuarioId)
            : materiaRepository.findByUsuarioIdAndArchivada(usuarioId, false);
        return materias.stream().map(MateriaResponse::de).toList();
    }

    public MateriaResponse obtener(Integer usuarioId, Integer materiaId) {
        return MateriaResponse.de(buscarDeUsuario(usuarioId, materiaId));
    }

    // Actualiza los datos generales de la materia. Las unidades y
    // evaluaciones, una vez cargadas, se gestionan por separado (fuera
    // del alcance minimo de la Etapa 1) para no perder el progreso ya
    // registrado al editar la materia.
    public MateriaResponse actualizar(Integer usuarioId, Integer materiaId, MateriaRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        materia.setNombre(request.nombre());
        materia.setProfesor(request.profesor());
        materia.setDificultad(request.dificultad());
        materia.setPeriodo(request.periodo());
        return MateriaResponse.de(materia);
    }

    public void eliminar(Integer usuarioId, Integer materiaId) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        materiaRepository.delete(materia);
        // El material de estudio vive en MongoDB, que no borra en cascada: se limpia aca.
        materialService.eliminarDeMateria(usuarioId, materiaId);
    }

    public MateriaResponse archivar(Integer usuarioId, Integer materiaId) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        materia.setArchivada(true);
        return MateriaResponse.de(materia);
    }

    public MateriaResponse registrarNotaFinal(Integer usuarioId, Integer materiaId, NotaFinalRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);

        EstadoMateria estadoFinal;
        try {
            estadoFinal = EstadoMateria.valueOf(request.estado());
        } catch (IllegalArgumentException ex) {
            throw new EstadoFinalInvalidoException(request.estado());
        }
        if (estadoFinal != EstadoMateria.APROBADA && estadoFinal != EstadoMateria.DESAPROBADA) {
            throw new EstadoFinalInvalidoException(request.estado());
        }

        materia.setNotaFinal(request.notaFinal());
        materia.setEstado(estadoFinal);
        return MateriaResponse.de(materia);
    }

    // Actualiza el avance (0 a 100) de una unidad de la materia.
    public MateriaResponse actualizarProgresoUnidad(Integer usuarioId, Integer materiaId, Integer unidadId, ProgresoUnidadRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        Unidad unidad = materia.getUnidades().stream()
            .filter(u -> unidadId.equals(u.getId()))
            .findFirst()
            .orElseThrow(() -> new UnidadNoEncontradaException(unidadId));
        unidad.setProgreso(request.progreso());
        return MateriaResponse.de(materia);
    }

    // Cambia (o borra, con null) las horas estimadas de una unidad. Es un dato opcional
    // que usa el motor de planificacion; no toca el avance.
    public MateriaResponse actualizarHorasUnidad(Integer usuarioId, Integer materiaId, Integer unidadId, HorasUnidadRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        Unidad unidad = materia.getUnidades().stream()
            .filter(u -> unidadId.equals(u.getId()))
            .findFirst()
            .orElseThrow(() -> new UnidadNoEncontradaException(unidadId));
        unidad.setHorasEstimadas(request.horasEstimadas());
        return MateriaResponse.de(materia);
    }

    // Agrega una unidad a una materia que ya existe: queda al final de la lista, sin avance.
    public MateriaResponse agregarUnidad(Integer usuarioId, Integer materiaId, NuevaUnidadRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        short orden = (short) (materia.getUnidades().stream().mapToInt(u -> u.getOrden()).max().orElse(0) + 1);
        materia.agregarUnidad(new Unidad(request.nombre().trim(), orden, request.horasEstimadas()));
        // saveAndFlush para que la unidad nueva ya tenga su id en la respuesta.
        return MateriaResponse.de(materiaRepository.saveAndFlush(materia));
    }

    // Agrega una evaluacion a una materia que ya existe (sin nota). Quedara pendiente de preparar:
    // el estudiante puede recalcular su plan para que la incluya.
    public MateriaResponse agregarEvaluacion(Integer usuarioId, Integer materiaId, EvaluacionRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        materia.agregarEvaluacion(new Evaluacion(convertirTipo(request.tipo()), request.titulo().trim(), request.fecha(), request.peso()));
        // saveAndFlush para que la evaluacion nueva ya tenga su id en la respuesta.
        return MateriaResponse.de(materiaRepository.saveAndFlush(materia));
    }

    // Elimina una unidad y todo lo que dependia de ella:
    //  - las sesiones PENDIENTES del plan para esa unidad se quitan (ya no hay que estudiarla);
    //  - las que ya quedaron registradas se conservan en el historial, sin la unidad;
    //  - el material de estudio asociado se borra (metadata en MongoDB y archivos).
    // Las unidades que quedan se renumeran para que no queden huecos (1, 2, 3...).
    public MateriaResponse eliminarUnidad(Integer usuarioId, Integer materiaId, Integer unidadId) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        Unidad unidad = materia.getUnidades().stream()
            .filter(u -> unidadId.equals(u.getId()))
            .findFirst()
            .orElseThrow(() -> new UnidadNoEncontradaException(unidadId));

        actividadRepository.eliminarPendientesDeUnidad(unidadId);
        actividadRepository.quitarUnidad(unidadId);
        materia.quitarUnidad(unidad);
        short orden = 1;
        for (Unidad restante : materia.getUnidades()) {
            restante.setOrden(orden++);
        }
        // Lo ultimo, porque MongoDB no participa de la transaccion: si algo fallo antes, no se borro nada.
        materialService.eliminarDeUnidad(usuarioId, materiaId, unidadId);
        return MateriaResponse.de(materia);
    }

    // Cambia la fecha de una evaluacion. No toca el plan: despues hay que replanificar
    // (evento CAMBIO_EVALUACION de CU-04), porque las sesiones se armaron con la fecha anterior.
    public MateriaResponse actualizarFechaEvaluacion(Integer usuarioId, Integer materiaId, Integer evaluacionId, FechaEvaluacionRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        buscarEvaluacion(materia, evaluacionId).setFecha(request.fecha());
        return MateriaResponse.de(materia);
    }

    // Elimina una evaluacion. Las sesiones PENDIENTES del plan para prepararla se quitan; las ya
    // registradas se conservan en el historial sin la evaluacion.
    public MateriaResponse eliminarEvaluacion(Integer usuarioId, Integer materiaId, Integer evaluacionId) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        Evaluacion evaluacion = buscarEvaluacion(materia, evaluacionId);
        actividadRepository.eliminarPendientesDeEvaluacion(evaluacionId);
        actividadRepository.quitarEvaluacion(evaluacionId);
        materia.quitarEvaluacion(evaluacion);
        return MateriaResponse.de(materia);
    }

    private Evaluacion buscarEvaluacion(Materia materia, Integer evaluacionId) {
        return materia.getEvaluaciones().stream()
            .filter(e -> evaluacionId.equals(e.getId()))
            .findFirst()
            .orElseThrow(() -> new EvaluacionNoEncontradaException(evaluacionId));
    }

    // Registra la nota de una evaluacion ya rendida.
    public MateriaResponse registrarNotaEvaluacion(Integer usuarioId, Integer materiaId, Integer evaluacionId, NotaEvaluacionRequest request) {
        Materia materia = buscarDeUsuario(usuarioId, materiaId);
        Evaluacion evaluacion = materia.getEvaluaciones().stream()
            .filter(e -> evaluacionId.equals(e.getId()))
            .findFirst()
            .orElseThrow(() -> new EvaluacionNoEncontradaException(evaluacionId));
        evaluacion.setNota(request.nota());
        return MateriaResponse.de(materia);
    }

    private TipoEvaluacion convertirTipo(String tipo) {
        try {
            return TipoEvaluacion.valueOf(tipo);
        } catch (IllegalArgumentException ex) {
            throw new TipoEvaluacionInvalidoException(tipo);
        }
    }

    private Materia buscarDeUsuario(Integer usuarioId, Integer materiaId) {
        return materiaRepository.findByIdAndUsuarioId(materiaId, usuarioId)
            .orElseThrow(() -> new MateriaNoEncontradaException(materiaId));
    }
}
