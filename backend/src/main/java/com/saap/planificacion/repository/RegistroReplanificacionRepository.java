package com.saap.planificacion.repository;

import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.RegistroReplanificacion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RegistroReplanificacionRepository extends JpaRepository<RegistroReplanificacion, Integer> {

    // Historial de un plan, la mas reciente primero.
    List<RegistroReplanificacion> findByPlanIdOrderByFechaDesc(Integer planId);

    // La ultima replanificacion de un plan (de cualquier origen): es la referencia del detector de desvio.
    Optional<RegistroReplanificacion> findFirstByPlanIdOrderByFechaDesc(Integer planId);

    // Cuantas replanificaciones de un origen hubo desde una fecha (UTC): para la regla de una automatica por dia.
    long countByPlanIdAndOrigenAndFechaGreaterThanEqual(Integer planId, OrigenReplanificacion origen, LocalDateTime desde);
}
