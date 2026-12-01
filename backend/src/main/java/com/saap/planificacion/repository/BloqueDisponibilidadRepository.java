package com.saap.planificacion.repository;

import com.saap.planificacion.model.BloqueDisponibilidad;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface BloqueDisponibilidadRepository extends JpaRepository<BloqueDisponibilidad, Integer> {

    List<BloqueDisponibilidad> findByUsuarioId(Integer usuarioId);

    List<BloqueDisponibilidad> findByUsuarioIdAndRecurrenteTrueAndDiaSemana(Integer usuarioId, Short diaSemana);

    List<BloqueDisponibilidad> findByUsuarioIdAndRecurrenteFalseAndFecha(Integer usuarioId, LocalDate fecha);

    Optional<BloqueDisponibilidad> findByIdAndUsuarioId(Integer id, Integer usuarioId);
}
