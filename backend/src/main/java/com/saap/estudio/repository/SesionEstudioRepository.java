package com.saap.estudio.repository;

import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.SesionEstudio;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

// Como la sesion no tiene usuario_id, siempre se consulta por los ids de
// las materias del usuario autenticado.
public interface SesionEstudioRepository extends JpaRepository<SesionEstudio, Integer> {

    Optional<SesionEstudio> findFirstByMateriaIdInAndEstado(Collection<Integer> materiaIds, EstadoSesion estado);

    List<SesionEstudio> findByMateriaIdInOrderByFechaInicioDesc(Collection<Integer> materiaIds);

    // Sesiones ya cerradas de unas materias, para saber cuanto se estudio de cada unidad (planificador).
    List<SesionEstudio> findByMateriaIdInAndEstadoIn(Collection<Integer> materiaIds, Collection<EstadoSesion> estados);

    // Sesiones que empezaron en [desde, hasta) (fechas en UTC), para el dashboard.
    List<SesionEstudio> findByMateriaIdInAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(
        Collection<Integer> materiaIds, LocalDateTime desde, LocalDateTime hasta);
}
