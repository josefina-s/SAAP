package com.saap.planificacion.service;

import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.PlanEstudioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// Barrido de vencidas y finalizacion de planes (Fase B, paso 3.1).
// Referencia: lunes 26/10/2026 09:00 en Buenos Aires (12:00 UTC); hoy empieza a las 03:00 UTC.
@ExtendWith(MockitoExtension.class)
class BarridoServiceTest {

    private static final Integer USUARIO = 1;
    private static final LocalDateTime AHORA_UTC = LocalDateTime.of(2026, 10, 26, 12, 0);

    @Mock
    private PlanEstudioRepository planRepository;
    @Mock
    private jakarta.persistence.EntityManager entityManager;

    private BarridoService barrido;

    @BeforeEach
    void preparar() {
        barrido = new BarridoService(planRepository, entityManager, Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC));
    }

    private ActividadPlanificada actividad(LocalDateTime finUtc) {
        return new ActividadPlanificada(1, 11, null, finUtc.minusHours(1), finUtc, (short) 3);
    }

    private PlanEstudio planActivo(LocalDate fechaFin, ActividadPlanificada... actividades) {
        PlanEstudio plan = new PlanEstudio(USUARIO, TipoPlan.APRENDIZAJE, LocalDateTime.of(2026, 10, 20, 12, 0),
            LocalDate.of(2026, 10, 20), fechaFin);
        ReflectionTestUtils.setField(plan, "id", 7);
        for (ActividadPlanificada actividad : actividades) {
            plan.agregarActividad(actividad);
        }
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        return plan;
    }

    @Test
    void marcaNoCumplidasLasPendientesDeDiasCerradosConSuFechaDeEstado() {
        ActividadPlanificada ayer = actividad(LocalDateTime.of(2026, 10, 25, 23, 0)); // 25/10 20:00 en Buenos Aires
        planActivo(LocalDate.of(2026, 11, 10), ayer);

        BarridoService.Resultado resultado = barrido.barrer(USUARIO);

        assertThat(ayer.getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        assertThat(ayer.getFechaEstado()).isEqualTo(AHORA_UTC);
        assertThat(resultado.marcadas()).isEqualTo(1);
        assertThat(resultado.planFinalizado()).isFalse();
    }

    @Test
    void lasActividadesDeHoyNoSeTocanAunqueSuHorarioYaPaso() {
        // 26/10 02:00 y 08:00 en Buenos Aires: hoy, ya terminadas, pero el dia no se cerro.
        ActividadPlanificada deMadrugada = actividad(LocalDateTime.of(2026, 10, 26, 5, 0));
        ActividadPlanificada deLaManana = actividad(LocalDateTime.of(2026, 10, 26, 11, 0));
        planActivo(LocalDate.of(2026, 11, 10), deMadrugada, deLaManana);

        BarridoService.Resultado resultado = barrido.barrer(USUARIO);

        assertThat(deMadrugada.getEstado()).isEqualTo(EstadoActividad.PENDIENTE);
        assertThat(deLaManana.getEstado()).isEqualTo(EstadoActividad.PENDIENTE);
        assertThat(resultado.marcadas()).isZero();
    }

    @Test
    void noTocaLasActividadesQueYaCambiaronDeEstado() {
        ActividadPlanificada cumplida = actividad(LocalDateTime.of(2026, 10, 24, 23, 0));
        cumplida.setEstado(EstadoActividad.CUMPLIDA, LocalDateTime.of(2026, 10, 24, 22, 0));
        ActividadPlanificada reprogramada = actividad(LocalDateTime.of(2026, 10, 24, 23, 0));
        reprogramada.setEstado(EstadoActividad.REPROGRAMADA, LocalDateTime.of(2026, 10, 24, 12, 0));
        planActivo(LocalDate.of(2026, 11, 10), cumplida, reprogramada);

        assertThat(barrido.barrer(USUARIO).marcadas()).isZero();
        assertThat(cumplida.getEstado()).isEqualTo(EstadoActividad.CUMPLIDA);
        assertThat(reprogramada.getEstado()).isEqualTo(EstadoActividad.REPROGRAMADA);
    }

    @Test
    void finalizaElPlanCuyaFechaDeFinYaPaso() {
        PlanEstudio plan = planActivo(LocalDate.of(2026, 10, 25));

        BarridoService.Resultado resultado = barrido.barrer(USUARIO);

        assertThat(plan.getEstado()).isEqualTo(EstadoPlan.FINALIZADO);
        assertThat(plan.getFechaCierre()).isEqualTo(AHORA_UTC);
        assertThat(resultado.planFinalizado()).isTrue();
    }

    @Test
    void unPlanQueTerminaHoySigueActivo() {
        PlanEstudio plan = planActivo(LocalDate.of(2026, 10, 26));

        barrido.barrer(USUARIO);

        assertThat(plan.getEstado()).isEqualTo(EstadoPlan.ACTIVO);
        assertThat(plan.getFechaCierre()).isNull();
    }

    @Test
    void alFinalizarUnPlanSusPendientesVencidasQuedanNoCumplidas() {
        ActividadPlanificada ultima = actividad(LocalDateTime.of(2026, 10, 25, 23, 0));
        PlanEstudio plan = planActivo(LocalDate.of(2026, 10, 25), ultima);

        barrido.barrer(USUARIO);

        assertThat(ultima.getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        assertThat(plan.getEstado()).isEqualTo(EstadoPlan.FINALIZADO);
    }

    @Test
    void sinPlanActivoNoHaceNada() {
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        BarridoService.Resultado resultado = barrido.barrer(USUARIO);

        assertThat(resultado.marcadas()).isZero();
        assertThat(resultado.planFinalizado()).isFalse();
    }

    @Test
    void siMarcaActividadesForzaLaVersionDelPlanYSiNoCambiaNadaNo() {
        ActividadPlanificada ayer = actividad(LocalDateTime.of(2026, 10, 25, 23, 0));
        PlanEstudio plan = planActivo(LocalDate.of(2026, 11, 10), ayer);

        barrido.barrer(USUARIO);

        org.mockito.Mockito.verify(entityManager).lock(plan, jakarta.persistence.LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    }

    @Test
    void sinNadaParaMarcarNoTocaLaVersion() {
        planActivo(LocalDate.of(2026, 11, 10), actividad(LocalDateTime.of(2026, 10, 26, 11, 0)));

        barrido.barrer(USUARIO);

        org.mockito.Mockito.verify(entityManager, org.mockito.Mockito.never()).lock(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
