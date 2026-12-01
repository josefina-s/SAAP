package com.saap.agente.repository;

import com.saap.agente.model.Alerta;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AlertaRepository extends JpaRepository<Alerta, Integer> {

    List<Alerta> findByUsuarioIdOrderByFechaDescIdDesc(Integer usuarioId);

    // Filtra por el dueno: nunca devuelve la alerta de otro usuario.
    Optional<Alerta> findByIdAndUsuarioId(Integer id, Integer usuarioId);

    // Para no repetir la misma alerta: ya hubo una con esa clave desde la fecha dada.
    boolean existsByUsuarioIdAndClaveAndFechaAfter(Integer usuarioId, String clave, LocalDateTime desde);

    // Alertas sin leer de un plan creadas hasta un momento dado (las que una replanificacion deja resueltas).
    List<Alerta> findByUsuarioIdAndPlanIdAndLeidaFalseAndFechaLessThanEqual(Integer usuarioId, Integer planId, LocalDateTime hasta);

    // Alertas basicas (sin IA) recientes y sin leer, para reintentar su redaccion (CU-06 E1).
    List<Alerta> findByGeneradaConIaFalseAndLeidaFalseAndFechaAfter(LocalDateTime desde);
}
