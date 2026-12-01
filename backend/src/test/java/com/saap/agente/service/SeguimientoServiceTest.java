package com.saap.agente.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.TipoEvaluacion;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.agente.ia.AlertaRedactada;
import com.saap.agente.ia.FakeAgenteIA;
import com.saap.agente.model.Alerta;
import com.saap.agente.ia.DesvioDetectado;
import com.saap.agente.repository.AlertaRepository;
import com.saap.planificacion.model.MotivoReplanificacion;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.RegistroReplanificacion;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.PlanEstudioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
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

// Tests de CU-06 (agente de seguimiento) con repositorios simulados y un agente falso.
// "Ahora" es lunes 26/10/2026, 09:00 en Buenos Aires (12:00 UTC).
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SeguimientoServiceTest {

    private static final Integer USUARIO = 1;

    @Mock
    private PlanEstudioRepository planRepository;
    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private DashboardService dashboardService;
    @Mock
    private AlertaRepository alertaRepository;
    @Mock
    private RegistroReplanificacionRepository registroRepository;

    private final FakeAgenteIA agente = new FakeAgenteIA();
    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);
    private SeguimientoService servicio;
    private PlanEstudio plan;
    private Materia algebra;

    // Lo que devuelve el dashboard simulado: cumplimiento de los ultimos 14 dias y estudio de los ultimos 7.
    private int cumplidas14 = 0;
    private int noCumplidas14 = 0;
    private int minutosAlgebra7 = 0;

    @BeforeEach
    void preparar() {
        servicio = new SeguimientoService(planRepository, materiaRepository, dashboardService, alertaRepository, registroRepository, agente,
            new ObjectMapper(), reloj, mock(PlatformTransactionManager.class), 2);

        plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN, LocalDateTime.of(2026, 10, 1, 12, 0), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 30));
        ReflectionTestUtils.setField(plan, "id", 7);
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));

        algebra = new Materia(USUARIO, "Algebra", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(algebra, "id", 1);
        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(algebra));

        when(alertaRepository.save(any(Alerta.class))).thenAnswer(i -> i.getArgument(0));
        when(dashboardService.obtener(eq(USUARIO), any(LocalDate.class), any(LocalDate.class), any())).thenAnswer(invocacion -> {
            LocalDate desde = invocacion.getArgument(1);
            LocalDate hasta = invocacion.getArgument(2);
            boolean ventanaDe14 = ChronoUnit.DAYS.between(desde, hasta) == 13;
            return dashboard(ventanaDe14);
        });
    }

    // ---- helpers ----------------------------------------------------------

    private DashboardResponse dashboard(boolean ventanaDe14) {
        Integer porcentaje = ventanaDe14 && (cumplidas14 + noCumplidas14) > 0
            ? (int) Math.round(100.0 * cumplidas14 / (cumplidas14 + noCumplidas14)) : null;
        DashboardResponse.Cumplimiento cumplimiento = new DashboardResponse.Cumplimiento(
            ventanaDe14 ? cumplidas14 : 0, ventanaDe14 ? noCumplidas14 : 0, 0, 0, porcentaje, 0, 0, 0, List.of());
        DashboardResponse.Horas horas = new DashboardResponse.Horas(
            minutosAlgebra7, minutosAlgebra7 > 0 ? 1 : 0, 0, null,
            minutosAlgebra7 > 0 ? List.of(new DashboardResponse.MinutosPorMateria(1, "Algebra", minutosAlgebra7, 1)) : List.of(),
            List.of(), List.of(), List.of());
        DashboardResponse.Notas notas = new DashboardResponse.Notas(0, null, null, 0, 0, List.of(), List.of());
        return new DashboardResponse(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 26), null, horas, List.of(), cumplimiento, notas);
    }

    // Actividad del plan en el pasado o el futuro (hora UTC).
    private void actividad(String inicioUtc, EstadoActividad estado) {
        LocalDateTime inicio = LocalDateTime.parse(inicioUtc);
        ActividadPlanificada actividad = new ActividadPlanificada(1, null, null, inicio, inicio.plusHours(2), (short) 3);
        actividad.setEstado(estado);
        plan.agregarActividad(actividad);
    }

    private void evaluacion(int id, LocalDate fecha, Integer nota) {
        Evaluacion evaluacion = new Evaluacion(TipoEvaluacion.PARCIAL, "Parcial " + id, fecha, (short) 5);
        ReflectionTestUtils.setField(evaluacion, "id", id);
        if (nota != null) {
            evaluacion.setNota(BigDecimal.valueOf(nota));
        }
        algebra.agregarEvaluacion(evaluacion);
    }

    private void unidadConProgreso(int progreso) {
        Unidad unidad = new Unidad("Matrices", (short) 1);
        ReflectionTestUtils.setField(unidad, "id", 11);
        unidad.setProgreso((short) progreso);
        algebra.agregarUnidad(unidad);
    }

    // ---- sin desvios ----------------------------------------------------------

    @Test
    void sinPlanActivoNoSeGeneraNada() {
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
        verify(alertaRepository, never()).save(any());
    }

    @Test
    void sinDesviosRelevantesNoSeGeneraNingunaAlerta() {
        // flujo alternativo A: todo viene bien
        actividad("2026-10-23T21:00:00", EstadoActividad.CUMPLIDA);
        actividad("2026-10-28T21:00:00", EstadoActividad.PENDIENTE);
        cumplidas14 = 5;
        evaluacion(101, LocalDate.of(2026, 11, 30), null);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
        assertThat(agente.desvios).isEmpty(); // ni siquiera se le pide nada a la IA
    }

    // ---- SESIONES_VENCIDAS -------------------------------------------------------

    @Test
    void variasSesionesVencidasSinMarcarGeneranUnaAlertaRedactadaPorLaIA() {
        actividad("2026-10-22T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-24T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-28T21:00:00", EstadoActividad.PENDIENTE); // futura: no cuenta

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        Alerta alerta = alertas.get(0);
        assertThat(alerta.getMensaje()).isEqualTo("Alerta redactada por la IA");
        assertThat(alerta.getSugerencia()).isEqualTo("Sugerencia de la IA");
        assertThat(alerta.isGeneradaConIa()).isTrue();
        assertThat(alerta.isLeida()).isFalse();
        assertThat(alerta.getUsuarioId()).isEqualTo(USUARIO);
        assertThat(alerta.getPlanId()).isEqualTo(7);
        assertThat(alerta.getClave()).isEqualTo("SESIONES_VENCIDAS:7:3");
        assertThat(alerta.getFecha()).isEqualTo(LocalDateTime.of(2026, 10, 26, 12, 0)); // en UTC
        // a la IA se le pasan los datos del desvio, que son los que sustentan la alerta
        assertThat(agente.desvios.get(0).tipo()).isEqualTo("SESIONES_VENCIDAS");
        assertThat(agente.desvios.get(0).mensajeBase()).contains("3 sesiones").contains("Algebra");
        assertThat(agente.desvios.get(0).datosJson()).contains("\"cantidad\":3");
    }

    @Test
    void unaSolaSesionVencidaNoAlcanzaParaAvisar() {
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void lasNoCumplidasAnterioresALaUltimaReplanificacionNoVuelvenAAvisar() {
        // ya se atendieron en la replanificacion del 25/10: no hay nada pendiente
        actividad("2026-10-22T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-23T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-24T21:00:00", EstadoActividad.NO_CUMPLIDA);
        replanificadaElDia(LocalDateTime.of(2026, 10, 25, 12, 0));

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void lasNoCumplidasPosterioresALaUltimaReplanificacionSiCuentan() {
        // el barrido ya las marco NO_CUMPLIDA, pero siguen sin atenderse
        actividad("2026-10-22T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-23T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-24T21:00:00", EstadoActividad.PENDIENTE);

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).getClave()).isEqualTo("SESIONES_VENCIDAS:7:3");
    }

    @Test
    void aMedianocheContandoLasDosCosasNoHayHuecoEntreElSeguimientoYElBarrido() {
        // Martes 27/10 00:00 en Buenos Aires (03:00 UTC): el seguimiento de las 00:00 corre ANTES que el
        // barrido de las 00:30. Una sesion de ayer todavia es PENDIENTE y otra ya fue marcada NO_CUMPLIDA.
        SeguimientoService aMedianoche = new SeguimientoService(planRepository, materiaRepository, dashboardService, alertaRepository,
            registroRepository, agente, new ObjectMapper(), Clock.fixed(Instant.parse("2026-10-27T03:00:00Z"), ZoneOffset.UTC),
            mock(PlatformTransactionManager.class), 2);
        actividad("2026-10-26T21:00:00", EstadoActividad.PENDIENTE);      // termina el 26/10 20:00 local
        actividad("2026-10-25T21:00:00", EstadoActividad.NO_CUMPLIDA);    // ya marcada por el barrido

        List<Alerta> alertas = aMedianoche.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).getClave()).isEqualTo("SESIONES_VENCIDAS:7:2");
    }

    @Test
    void noEmiteSesionesVencidasElDiaQueYaAvisoLaReplanificacionAutomatica() {
        actividad("2026-10-22T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-23T21:00:00", EstadoActividad.NO_CUMPLIDA);
        actividad("2026-10-24T21:00:00", EstadoActividad.NO_CUMPLIDA);
        when(alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(eq(USUARIO), eq("REPLANIFICACION_AUTOMATICA"), any())).thenReturn(true);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void emitirCreaLaAlertaConSuClaveYRespetaLaEspera() {
        DesvioDetectado datos = new DesvioDetectado("SOBRECARGA_PLAN", "SOBRECARGA_PLAN", "mensaje", "sugerencia", "{}");

        Optional<Alerta> primera = servicio.emitir(USUARIO, 7, datos, Duration.ofHours(48));
        when(alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(eq(USUARIO), eq("SOBRECARGA_PLAN"), any())).thenReturn(true);
        Optional<Alerta> repetida = servicio.emitir(USUARIO, 7, datos, Duration.ofHours(48));

        assertThat(primera).isPresent();
        assertThat(primera.get().getClave()).isEqualTo("SOBRECARGA_PLAN");
        assertThat(repetida).isEmpty();
    }

    private void replanificadaElDia(LocalDateTime fechaUtc) {
        RegistroReplanificacion registro = new RegistroReplanificacion(plan, fechaUtc, OrigenReplanificacion.MANUAL,
            MotivoReplanificacion.SOLICITUD_USUARIO, null, 1, 1, 0, false);
        when(registroRepository.findFirstByPlanIdOrderByFechaDesc(7)).thenReturn(Optional.of(registro));
    }

    // ---- fallback sin IA (E1) ------------------------------------------------------

    @Test
    void siLaIAFallaLaAlertaSaleConElTextoBasicoDeLasReglas() {
        agente.caido = true;
        actividad("2026-10-22T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).isGeneradaConIa()).isFalse();
        assertThat(alertas.get(0).getMensaje()).contains("Tenés 2 sesiones del plan que ya pasaron sin marcarse como cumplidas");
        assertThat(alertas.get(0).getSugerencia()).contains("replanificá");
    }

    @Test
    void masTardeSeReintentaLaRedaccionConIA() {
        Alerta basica = new Alerta(USUARIO, 7, LocalDateTime.of(2026, 10, 26, 8, 0), "texto basico", "sugerencia basica", false, "SESIONES_VENCIDAS:7:2");
        when(alertaRepository.findByGeneradaConIaFalseAndLeidaFalseAndFechaAfter(any())).thenReturn(List.of(basica));
        agente.alerta = new AlertaRedactada("Mensaje mejorado por la IA", "Sugerencia mejorada");

        int mejoradas = servicio.reintentarExplicaciones();

        assertThat(mejoradas).isEqualTo(1);
        assertThat(basica.isGeneradaConIa()).isTrue();
        assertThat(basica.getMensaje()).isEqualTo("Mensaje mejorado por la IA");
        verify(alertaRepository).save(basica);
        // la IA recibe el texto basico como base: no puede inventar datos nuevos
        assertThat(agente.desvios.get(0).mensajeBase()).isEqualTo("texto basico");
        assertThat(agente.desvios.get(0).tipo()).isEqualTo("SESIONES_VENCIDAS");
    }

    @Test
    void siLaIAsigueCaidaLasAlertasBasicasQuedanComoEstan() {
        Alerta basica = new Alerta(USUARIO, 7, LocalDateTime.of(2026, 10, 26, 8, 0), "texto basico", "sugerencia basica", false, "X:1");
        when(alertaRepository.findByGeneradaConIaFalseAndLeidaFalseAndFechaAfter(any())).thenReturn(List.of(basica));
        agente.caido = true;

        assertThat(servicio.reintentarExplicaciones()).isZero();
        assertThat(basica.isGeneradaConIa()).isFalse();
        assertThat(basica.getMensaje()).isEqualTo("texto basico");
        verify(alertaRepository, never()).save(any());
    }

    // ---- no repetir alertas -----------------------------------------------------------

    @Test
    void noSeRepiteLaMismaAlertaDentroDelTiempoDeEspera() {
        actividad("2026-10-22T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);
        when(alertaRepository.existsByUsuarioIdAndClaveAndFechaAfter(eq(USUARIO), eq("SESIONES_VENCIDAS:7:2"), any())).thenReturn(true);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
        verify(alertaRepository, never()).save(any());
        assertThat(agente.desvios).isEmpty(); // y tampoco se gasta una llamada a la IA
    }

    @Test
    void laEsperaDeLasSesionesVencidasEsDeUnDia() {
        actividad("2026-10-22T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);

        servicio.evaluar(USUARIO);

        ArgumentCaptor<LocalDateTime> desde = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(alertaRepository).existsByUsuarioIdAndClaveAndFechaAfter(eq(USUARIO), eq("SESIONES_VENCIDAS:7:2"), desde.capture());
        assertThat(desde.getValue()).isEqualTo(LocalDateTime.of(2026, 10, 25, 12, 0));
    }

    // ---- BAJO_CUMPLIMIENTO ---------------------------------------------------------------

    @Test
    void cumplirMenosDeLaMitadDeLoPlanificadoGeneraUnaAlerta() {
        cumplidas14 = 2;
        noCumplidas14 = 4;

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).getClave()).isEqualTo("BAJO_CUMPLIMIENTO:7:2026-10-26");
        assertThat(agente.desvios.get(0).mensajeBase()).contains("33%").contains("2 de 6");
    }

    @Test
    void conPocasActividadesVencidasNoSeAlertaPorBajoCumplimiento() {
        cumplidas14 = 0;
        noCumplidas14 = 3; // menos de 4 actividades: todavia no es significativo

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void conUnCumplimientoDeLaMitadOMasNoSeAlerta() {
        cumplidas14 = 3;
        noCumplidas14 = 3;

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void siYaHayAlertaPorSesionesVencidasNoSeAgregaLaDeBajoCumplimiento() {
        actividad("2026-10-22T21:00:00", EstadoActividad.PENDIENTE);
        actividad("2026-10-23T21:00:00", EstadoActividad.PENDIENTE);
        cumplidas14 = 1;
        noCumplidas14 = 5;

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).extracting(Alerta::getClave).containsExactly("SESIONES_VENCIDAS:7:2");
    }

    // ---- EVALUACION_PROXIMA ----------------------------------------------------------------

    @Test
    void unaEvaluacionCercanaConPocoAvanceYPocoEstudioGeneraUnaAlerta() {
        unidadConProgreso(20);
        evaluacion(101, LocalDate.of(2026, 10, 30), null); // en 4 dias
        minutosAlgebra7 = 30;

        List<Alerta> alertas = servicio.evaluar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).getClave()).isEqualTo("EVALUACION_PROXIMA:101");
        assertThat(agente.desvios.get(0).mensajeBase()).contains("Parcial 101").contains("Algebra").contains("en 4 días")
            .contains("20%").contains("30 min");
        assertThat(agente.desvios.get(0).datosJson()).contains("\"diasRestantes\":4");
    }

    @Test
    void conBuenAvanceNoSeAlertaPorLaEvaluacion() {
        unidadConProgreso(80);
        evaluacion(101, LocalDate.of(2026, 10, 30), null);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void siSeEstudioLoSuficienteEnLaSemanaNoSeAlerta() {
        unidadConProgreso(20);
        evaluacion(101, LocalDate.of(2026, 10, 30), null);
        minutosAlgebra7 = 150;

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void unaEvaluacionLejanaYaRendidaOQueEsHoyNoGeneraAlerta() {
        unidadConProgreso(20);
        evaluacion(101, LocalDate.of(2026, 11, 20), null); // en 25 dias
        evaluacion(102, LocalDate.of(2026, 10, 28), 8);    // ya tiene nota
        evaluacion(103, LocalDate.of(2026, 10, 26), null); // es hoy

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    @Test
    void lasMateriasArchivadasOCerradasNoGeneranAlertas() {
        unidadConProgreso(10);
        evaluacion(101, LocalDate.of(2026, 10, 30), null);
        algebra.setEstado(EstadoMateria.APROBADA);

        assertThat(servicio.evaluar(USUARIO)).isEmpty();
    }

    // ---- recorrido de todos los estudiantes ------------------------------------------------

    @Test
    void elSeguimientoRecorreSoloLosUsuariosConPlanActivoSinRepetir() {
        PlanEstudio otro = new PlanEstudio(2, TipoPlan.POR_EXAMEN, LocalDateTime.of(2026, 10, 1, 12, 0), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 30));
        PlanEstudio otroDelMismo = new PlanEstudio(1, TipoPlan.APRENDIZAJE, LocalDateTime.of(2026, 10, 1, 12, 0), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 30));
        when(planRepository.findByEstado(EstadoPlan.ACTIVO)).thenReturn(List.of(plan, otro, otroDelMismo));

        assertThat(servicio.usuariosConPlanActivo()).containsExactly(1, 2);
    }
}
