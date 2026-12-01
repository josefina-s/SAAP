package com.saap.planificacion.service;

import com.saap.common.util.ZonaHoraria;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.repository.PlanEstudioRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

// Barrido de vencidas (Fase B, replanificacion automatica). Deja el estado real en la base:
//  - Las actividades PENDIENTE de dias ya cerrados pasan a NO_CUMPLIDA (con su fecha de estado).
//    "Dia cerrado" = su fecha_fin es anterior al inicio de hoy (hora de Buenos Aires). Las de HOY
//    no se tocan hasta manana: el estudiante todavia puede iniciarlas o cargar una sesion manual.
//  - El plan ACTIVO cuya fecha_fin es anterior a hoy pasa a FINALIZADO (con su fecha de cierre).
// Un usuario a la vez; el plan se toma con bloqueo optimista, asi que si otra modificacion lo
// cambia al mismo tiempo, este barrido falla con un conflicto de version (quien llama lo ignora).
@Service
@Transactional
public class BarridoService {

    // Cuantas actividades se marcaron y si el plan paso a FINALIZADO.
    public record Resultado(int marcadas, boolean planFinalizado) {
    }

    private final PlanEstudioRepository planRepository;
    private final EntityManager entityManager;
    private final Clock reloj;

    public BarridoService(PlanEstudioRepository planRepository, EntityManager entityManager, Clock reloj) {
        this.planRepository = planRepository;
        this.entityManager = entityManager;
        this.reloj = reloj;
    }

    public Resultado barrer(Integer usuarioId) {
        Optional<PlanEstudio> activo = planRepository.findByUsuarioIdAndEstado(usuarioId, EstadoPlan.ACTIVO);
        if (activo.isEmpty()) {
            return new Resultado(0, false);
        }
        PlanEstudio plan = activo.get();

        LocalDateTime ahoraLocal = ZonaHoraria.ahoraLocal(reloj);
        LocalDate hoy = ahoraLocal.toLocalDate();
        LocalDateTime ahoraUtc = ZonaHoraria.aUtc(ahoraLocal);
        LocalDateTime inicioDeHoyUtc = ZonaHoraria.aUtc(hoy.atStartOfDay());

        int marcadas = 0;
        for (ActividadPlanificada actividad : plan.getActividades()) {
            if (actividad.getEstado() == EstadoActividad.PENDIENTE && actividad.getFechaFin().isBefore(inicioDeHoyUtc)) {
                actividad.setEstado(EstadoActividad.NO_CUMPLIDA, ahoraUtc);
                marcadas++;
            }
        }
        boolean finalizado = plan.getFechaFin().isBefore(hoy);
        if (finalizado) {
            plan.cerrar(EstadoPlan.FINALIZADO, ahoraUtc);
        }
        if (marcadas > 0 || finalizado) {
            // La version del plan sube aunque solo cambien actividades. Se pide con lock() sobre el plan ya
            // cargado: repetir la consulta con bloqueo sobre una entidad ya cargada no registra el incremento.
            entityManager.lock(plan, LockModeType.OPTIMISTIC_FORCE_INCREMENT);
            planRepository.save(plan);
        }
        return new Resultado(marcadas, finalizado);
    }
}
