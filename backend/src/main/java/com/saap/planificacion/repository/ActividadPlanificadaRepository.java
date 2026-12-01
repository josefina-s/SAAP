package com.saap.planificacion.repository;

import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ActividadPlanificadaRepository extends JpaRepository<ActividadPlanificada, Integer> {

    // Filtra por el dueno del plan: nunca devuelve actividades de otro usuario.
    Optional<ActividadPlanificada> findByIdAndPlanUsuarioId(Integer id, Integer usuarioId);

    // Al borrar una unidad: las sesiones que todavia no se hicieron para esa unidad dejan de tener
    // sentido y se quitan del plan...
    @Modifying(flushAutomatically = true)
    @Query("delete from ActividadPlanificada a where a.unidadId = :unidadId and a.estado = com.saap.planificacion.model.EstadoActividad.PENDIENTE")
    int eliminarPendientesDeUnidad(@Param("unidadId") Integer unidadId);

    // ...y las que ya quedaron registradas (cumplidas, no cumplidas, reprogramadas) se conservan
    // para el historial, pero sin la unidad (la columna unidad_id admite null).
    @Modifying(flushAutomatically = true)
    @Query("update ActividadPlanificada a set a.unidadId = null where a.unidadId = :unidadId")
    int quitarUnidad(@Param("unidadId") Integer unidadId);

    // Al borrar una evaluacion: las sesiones que todavia no se hicieron para prepararla se quitan
    // del plan; las ya registradas se conservan en el historial, sin la evaluacion
    // (la columna evaluacion_id admite null).
    @Modifying(flushAutomatically = true)
    @Query("delete from ActividadPlanificada a where a.evaluacionId = :evaluacionId and a.estado = com.saap.planificacion.model.EstadoActividad.PENDIENTE")
    int eliminarPendientesDeEvaluacion(@Param("evaluacionId") Integer evaluacionId);

    @Modifying(flushAutomatically = true)
    @Query("update ActividadPlanificada a set a.evaluacionId = null where a.evaluacionId = :evaluacionId")
    int quitarEvaluacion(@Param("evaluacionId") Integer evaluacionId);

    // Actividades de un estado en todos los planes del usuario (para contar repasos ya cumplidos
    // y la fecha del ultimo estudio de cada unidad).
    List<ActividadPlanificada> findByPlanUsuarioIdAndEstado(Integer usuarioId, EstadoActividad estado);

    // Actividades del usuario que empiezan en [desde, hasta) (fechas en UTC), de
    // cualquier plan: sirve para el historial de cumplimiento del dashboard.
    List<ActividadPlanificada> findByPlanUsuarioIdAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(
        Integer usuarioId, LocalDateTime desde, LocalDateTime hasta);
}
