package com.saap.planificacion.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.agente.ia.DesvioDetectado;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.agente.service.SeguimientoService;
import com.saap.planificacion.config.ReplanificacionAutomaticaProperties;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.PlanEstudioRepository;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import com.saap.planificacion.service.PlanService.ResultadoAutomatico;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Replanificacion automatica (Fase B, paso 3.3) con colaboradores simulados.
// "Ahora" es jueves 29/10/2026, 09:00 en Buenos Aires (12:00 UTC). El plan se creo el 20/10 y tiene
// dos actividades de 2 h no cumplidas los dias 27 y 28 (dias cerrados dentro de la ventana de 3 dias).
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReplanificacionAutomaticaServiceTest {

    private static final Integer USUARIO = 1;

    @Mock
    private BarridoService barrido;
    @Mock
    private PlanService planService;
    @Mock
    private PlanEstudioRepository planRepository;
    @Mock
    private RegistroReplanificacionRepository registroRepository;
    @Mock
    private SeguimientoService seguimiento;
    @Mock
    private AlertaRepository alertaRepository;

    private ReplanificacionAutomaticaProperties propiedades = new ReplanificacionAutomaticaProperties(true, 3, 0.30, 2, 60, 1);
    private ReplanificacionAutomaticaService servicio;
    private PlanEstudio plan;

    @BeforeEach
    void preparar() {
        plan = planConFaltas();
        when(barrido.barrer(anyInt())).thenReturn(new BarridoService.Resultado(0, false));
        crearServicio();
    }

    private void crearServicio() {
        servicio = new ReplanificacionAutomaticaService(barrido, planService, planRepository, registroRepository, alertaRepository, seguimiento, propiedades,
            new ObjectMapper(), Clock.fixed(Instant.parse("2026-10-29T12:00:00Z"), ZoneOffset.UTC), mock(PlatformTransactionManager.class));
    }

    private PlanEstudio planConFaltas() {
        PlanEstudio nuevo = new PlanEstudio(USUARIO, TipoPlan.APRENDIZAJE, LocalDateTime.of(2026, 10, 20, 12, 0),
            LocalDate.of(2026, 10, 20), LocalDate.of(2026, 11, 30));
        ReflectionTestUtils.setField(nuevo, "id", 7);
        for (int dia : new int[] {27, 28}) {
            LocalDateTime fin = LocalDateTime.of(2026, 10, dia, 23, 0); // 20:00 en Buenos Aires
            ActividadPlanificada actividad = new ActividadPlanificada(1, 11, null, fin.minusHours(2), fin, (short) 3);
            actividad.setEstado(EstadoActividad.NO_CUMPLIDA);
            nuevo.agregarActividad(actividad);
        }
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(nuevo));
        return nuevo;
    }

    private DesvioDetectado alertaEmitida(Duration espera) {
        ArgumentCaptor<DesvioDetectado> captor = ArgumentCaptor.forClass(DesvioDetectado.class);
        verify(seguimiento).emitir(eq(USUARIO), eq(7), captor.capture(), eq(espera));
        return captor.getValue();
    }

    @Test
    void conDesvioAplicaElCambioYAvisaPorUnaAlerta() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.aplicada(3, 2));

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isTrue();
        assertThat(resultado.resumen()).contains("3").contains("2");
        DesvioDetectado alerta = alertaEmitida(Duration.ZERO);
        assertThat(alerta.clave()).isEqualTo("REPLANIFICACION_AUTOMATICA");
        assertThat(alerta.mensajeBase()).contains("replanific").contains("2 de 2");
    }

    @Test
    void conSobrecargaNoAplicaYSoloAvisaConElFaltanteYUnaEsperaDe48Horas() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.sobrecarga(90));

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        DesvioDetectado alerta = alertaEmitida(Duration.ofHours(48));
        assertThat(alerta.clave()).isEqualTo("SOBRECARGA_PLAN");
        assertThat(alerta.mensajeBase()).contains("1,5 h");
        assertThat(alerta.sugerenciaBase()).contains("disponibilidad").contains("evaluación");
    }

    @Test
    void siLaPropuestaNoCambiaNadaNoHayAlerta() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.sinCambios());

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        verify(seguimiento, never()).emitir(anyInt(), anyInt(), any(), any());
    }

    @Test
    void sinDesvioNoSeCalculaNada() {
        plan.getActividades().forEach(a -> a.setEstado(EstadoActividad.CUMPLIDA));

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        verify(planService, never()).replanificarAutomaticamente(anyInt(), anyInt(), anyString());
    }

    @Test
    void ejecutarloDosVecesSeguidasReplanificaUnaSolaVez() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.aplicada(1, 1));
        // la segunda vez el historial ya tiene una replanificacion AUTOMATICA de hoy
        when(registroRepository.countByPlanIdAndOrigenAndFechaGreaterThanEqual(eq(7), eq(OrigenReplanificacion.AUTOMATICA), any()))
            .thenReturn(0L, 1L);

        assertThat(servicio.verificar(USUARIO).replanificado()).isTrue();
        assertThat(servicio.verificar(USUARIO).replanificado()).isFalse();

        verify(planService).replanificarAutomaticamente(eq(USUARIO), eq(7), anyString());
    }

    @Test
    void unPlanQueNoEstaActivoNoSeEvalua() {
        // DESCARTADO, FINALIZADO o REEMPLAZADO: no hay plan ACTIVO
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        verify(planService, never()).replanificarAutomaticamente(anyInt(), anyInt(), anyString());
    }

    @Test
    void unConflictoDeVersionNoEsUnErrorYSeReintentaEnElProximoCiclo() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenThrow(new ObjectOptimisticLockingFailureException("PlanEstudio", 7));

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        verify(seguimiento, never()).emitir(anyInt(), anyInt(), any(), any());
    }

    @Test
    void sinDisponibilidadNoSeRompeNada() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenThrow(new InformacionInsuficienteException("No tenes disponibilidad horaria cargada."));

        assertThat(servicio.verificar(USUARIO).replanificado()).isFalse();
    }

    @Test
    void conElInterruptorApagadoNoSeHaceNada() {
        propiedades = new ReplanificacionAutomaticaProperties(false, 3, 0.30, 2, 60, 1);
        crearServicio();

        ReplanificacionAutomaticaService.Resultado resultado = servicio.verificar(USUARIO);

        assertThat(resultado.replanificado()).isFalse();
        verify(barrido, never()).barrer(anyInt()); // ni se marcan NO_CUMPLIDA ni se finalizan planes
        verify(planService, never()).replanificarAutomaticamente(anyInt(), anyInt(), anyString());
    }

    @Test
    void soloActuaSobreElUsuarioPedido() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.sinCambios());

        servicio.verificar(USUARIO);

        verify(barrido).barrer(USUARIO);
        verify(barrido, never()).barrer(2);
        verify(planRepository, never()).findByUsuarioIdAndEstado(eq(2), any());
    }

    // ---- Alertas que la replanificacion deja resueltas ----------------------------------------

    private static final LocalDateTime AHORA_UTC = LocalDateTime.of(2026, 10, 29, 12, 0);

    private Alerta alerta(int planId, String clave) {
        return new Alerta(USUARIO, planId, AHORA_UTC.minusHours(3), "mensaje", "sugerencia", false, clave);
    }

    @Test
    void alAplicarMarcaComoLeidasLasAlertasDeSesionesVencidasYBajoCumplimientoDelPlan() {
        Alerta vencidas = alerta(7, "SESIONES_VENCIDAS:7:3");
        Alerta bajo = alerta(7, "BAJO_CUMPLIMIENTO:7:2026-10-26");
        Alerta evaluacion = alerta(7, "EVALUACION_PROXIMA:4");
        Alerta sobrecarga = alerta(7, "SOBRECARGA_PLAN");
        Alerta deOtroPlan = alerta(8, "SESIONES_VENCIDAS:8:2");
        // El repositorio solo devuelve lo del usuario y el plan 7, sin leer y anterior a la replanificacion
        when(alertaRepository.findByUsuarioIdAndPlanIdAndLeidaFalseAndFechaLessThanEqual(USUARIO, 7, AHORA_UTC))
            .thenReturn(List.of(vencidas, bajo, evaluacion, sobrecarga));
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.aplicada(3, 2));

        servicio.verificar(USUARIO);

        assertThat(vencidas.isLeida()).isTrue();
        assertThat(bajo.isLeida()).isTrue();
        assertThat(evaluacion.isLeida()).isFalse();
        assertThat(sobrecarga.isLeida()).isFalse();
        assertThat(deOtroPlan.isLeida()).isFalse();
    }

    @Test
    void conSobrecargaNoMarcaNingunaAlerta() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.sobrecarga(90));

        servicio.verificar(USUARIO);

        verify(alertaRepository, never()).findByUsuarioIdAndPlanIdAndLeidaFalseAndFechaLessThanEqual(anyInt(), anyInt(), any());
    }

    @Test
    void sinCambiosNoMarcaNingunaAlerta() {
        when(planService.replanificarAutomaticamente(eq(USUARIO), eq(7), anyString()))
            .thenReturn(ResultadoAutomatico.sinCambios());

        servicio.verificar(USUARIO);

        verify(alertaRepository, never()).findByUsuarioIdAndPlanIdAndLeidaFalseAndFechaLessThanEqual(anyInt(), anyInt(), any());
    }
}
