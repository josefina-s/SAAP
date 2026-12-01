package com.saap.planificacion.repository;

import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlanEstudioRepository extends JpaRepository<PlanEstudio, Integer> {

    Optional<PlanEstudio> findByUsuarioIdAndEstado(Integer usuarioId, EstadoPlan estado);

    // Todos los planes en un estado (el agente de seguimiento recorre los activos).
    List<PlanEstudio> findByEstado(EstadoPlan estado);

    Optional<PlanEstudio> findByIdAndUsuarioIdAndEstado(Integer id, Integer usuarioId, EstadoPlan estado);

    // Un plan del usuario en cualquier estado (para ver su historial).
    Optional<PlanEstudio> findByIdAndUsuarioId(Integer id, Integer usuarioId);

    // Para modificar el plan (actualizar, replanificar, cerrar): al terminar la transaccion la version
    // sube aunque solo hayan cambiado las actividades hijas. Si otra modificacion confirmo antes, falla.
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("select p from PlanEstudio p where p.id = :id and p.usuarioId = :usuarioId and p.estado = :estado")
    Optional<PlanEstudio> buscarParaModificar(@Param("id") Integer id, @Param("usuarioId") Integer usuarioId,
                                              @Param("estado") EstadoPlan estado);
}
