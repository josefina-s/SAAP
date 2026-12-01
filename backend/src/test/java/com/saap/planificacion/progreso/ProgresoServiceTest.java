package com.saap.planificacion.progreso;

import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.ModoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.config.ProgresoProperties;
import com.saap.planificacion.dto.InformeObjetivoResponse;
import com.saap.planificacion.dto.ProgresoResponse;
import com.saap.planificacion.dto.ReplanificacionHistorialResponse;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.progreso.CalculadorProgreso.EstadoGeneral.Nivel;
import com.saap.planificacion.repository.PlanEstudioRepository;
import com.saap.planificacion.service.PlanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Hoy es miercoles 4/11/2026 a las 12:00 (hora de Buenos Aires). Las horas de las actividades y
// las sesiones se guardan en UTC (3 horas mas que la local).
class ProgresoServiceTest {

    private static final int USUARIO = 5;
    private static final int PLAN = 7;

    private final PlanEstudioRepository planRepository = mock(PlanEstudioRepository.class);
    private final MateriaRepository materiaRepository = mock(MateriaRepository.class);
    private final SesionEstudioRepository sesionRepository = mock(SesionEstudioRepository.class);
    private final PlanService planService = mock(PlanService.class);
    private final Clock reloj = Clock.fixed(Instant.parse("2026-11-04T15:00:00Z"), ZoneOffset.UTC);
    private final int topePorSesion = ConfiguracionMotor.porDefecto().cumplidoMaxSesionMin();

    private ProgresoService servicio;
    private PlanEstudio plan;
    private final List<SesionEstudio> sesiones = new ArrayList<>();

    @BeforeEach
    void preparar() {
        servicio = new ProgresoService(planRepository, materiaRepository, sesionRepository, planService, reloj,
            ConfiguracionMotor.porDefecto(), new ProgresoProperties(0.90, 0.70, 10));

        Materia algebra = new Materia(USUARIO, "Algebra", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(algebra, "id", 1);
        Unidad matrices = new Unidad("Matrices", (short) 1, null);
        ReflectionTestUtils.setField(matrices, "id", 11);
        ReflectionTestUtils.setField(matrices, "progreso", (short) 50);
        algebra.agregarUnidad(matrices);
        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(algebra));
        when(sesionRepository.findByMateriaIdInAndEstadoIn(any(), any())).thenAnswer(i -> sesiones);

        plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN, LocalDateTime.of(2026, 10, 26, 15, 0),
            LocalDate.of(2026, 10, 26), LocalDate.of(2026, 11, 10));
        ReflectionTestUtils.setField(plan, "id", PLAN);
        when(planRepository.findByIdAndUsuarioId(PLAN, USUARIO)).thenReturn(Optional.of(plan));
    }

    // Una actividad de 60 minutos que termina el dia indicado de noviembre a las 11:00 locales.
    private ActividadPlanificada actividad(int id, int dia, EstadoActividad estado) {
        LocalDateTime finUtc = LocalDateTime.of(2026, 11, dia, 14, 0);
        ActividadPlanificada a = new ActividadPlanificada(1, 11, null, finUtc.minusHours(1), finUtc, (short) 3);
        ReflectionTestUtils.setField(a, "id", id);
        if (estado != EstadoActividad.PENDIENTE) {
            a.setEstado(estado, finUtc);
        }
        plan.agregarActividad(a);
        return a;
    }

    // Sesion de estudio cerrada vinculada a una actividad (o a ninguna si actividadId es null).
    private SesionEstudio sesion(Integer actividadId, LocalDateTime inicioUtc, int minutos) {
        SesionEstudio s = SesionEstudio.iniciar(1, actividadId, ModoSesion.ESTUDIO, null, inicioUtc);
        s.cerrar(EstadoSesion.FINALIZADA, inicioUtc.plusMinutes(minutos), minutos);
        sesiones.add(s);
        return s;
    }

    private static final LocalDateTime AYER_UTC = LocalDateTime.of(2026, 11, 3, 13, 0);

    // ---- Usuario ajeno ----

    @Test
    void unPlanAjenoDa404YNoConsultaNada() {
        assertThatThrownBy(() -> servicio.obtener(99, PLAN)).isInstanceOf(PlanNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.obtener(USUARIO, 12345)).isInstanceOf(PlanNoEncontradoException.class);

        verifyNoInteractions(materiaRepository, sesionRepository, planService);
    }

    @Test
    void elMensajeDel404DelProgresoDiceQueNoSeEncontroEsePlan() {
        assertThatThrownBy(() -> servicio.obtener(99, PLAN))
            .isInstanceOf(PlanNoEncontradoException.class)
            .hasMessage("No se encontró ese plan de estudio");
    }

    @Test
    void elMensajeDelOtroConstructorNoCambia() {
        // Las demas rutas (obtener el plan activo, actualizar, eliminar) siguen con su mensaje.
        assertThat(new PlanNoEncontradoException().getMessage()).isEqualTo("No se encontro un plan de estudio activo");
    }

    // ---- Calculo con datos reales ----

    @Test
    void sinActividadesVencidasNoHayPorcentaje() {
        actividad(1, 6, EstadoActividad.PENDIENTE);

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().general().nivel()).isEqualTo(Nivel.SIN_VENCIDAS);
        assertThat(respuesta.progreso().general().porcentaje()).isNull();
    }

    @Test
    void lasSesionesVinculadasSumanSusMinutosHastaElTopePorSesion() {
        ActividadPlanificada a = actividad(1, 3, EstadoActividad.CUMPLIDA);
        sesion(a.getId(), AYER_UTC, 30);
        sesion(a.getId(), AYER_UTC.plusHours(2), 500); // una sesion olvidada abierta: cuenta solo el tope

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().general().minutosPlanificados()).isEqualTo(60);
        assertThat(respuesta.progreso().general().minutosRealizados()).isEqualTo(30 + topePorSesion);
    }

    @Test
    void laSesionManualSinActividadDentroDelPlanVaAEstudioFueraDelPlan() {
        ActividadPlanificada a = actividad(1, 3, EstadoActividad.CUMPLIDA);
        sesion(a.getId(), AYER_UTC, 60);
        sesion(null, AYER_UTC.plusHours(3), 40);

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().estudioFueraDelPlanMinutos()).isEqualTo(40);
        assertThat(respuesta.progreso().general().minutosRealizados()).isEqualTo(60);
    }

    @Test
    void laSesionManualAnteriorAlPlanNoCuenta() {
        actividad(1, 3, EstadoActividad.CUMPLIDA);
        sesion(null, LocalDateTime.of(2026, 10, 20, 15, 0), 90); // el plan empezo el 26/10

        assertThat(servicio.obtener(USUARIO, PLAN).progreso().estudioFueraDelPlanMinutos()).isZero();
    }

    @Test
    void laSesionDeUnaActividadReprogramadaVaAFueraDelPlanYNoSeCuentaDosVeces() {
        ActividadPlanificada cumplida = actividad(1, 3, EstadoActividad.CUMPLIDA);
        ActividadPlanificada reprogramada = actividad(2, 2, EstadoActividad.REPROGRAMADA);
        sesion(cumplida.getId(), AYER_UTC, 60);
        sesion(reprogramada.getId(), AYER_UTC.minusDays(1), 25);

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().general().minutosRealizados()).isEqualTo(60);
        assertThat(respuesta.progreso().estudioFueraDelPlanMinutos()).isEqualTo(25);
    }

    @Test
    void lasSesionesSinDuracionSeIgnoran() {
        ActividadPlanificada a = actividad(1, 3, EstadoActividad.CUMPLIDA);
        sesiones.add(SesionEstudio.iniciar(1, a.getId(), ModoSesion.ESTUDIO, null, AYER_UTC)); // sigue en curso: sin duracion

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().general().minutosRealizados()).isZero();
        assertThat(respuesta.progreso().estudioFueraDelPlanMinutos()).isZero();
    }

    @Test
    void laRespuestaTraeNombresDeMateriaYDeUnidad() {
        actividad(1, 3, EstadoActividad.CUMPLIDA);

        ProgresoResponse respuesta = servicio.obtener(USUARIO, PLAN);

        assertThat(respuesta.progreso().materias().get(0).materiaNombre()).isEqualTo("Algebra");
        assertThat(respuesta.progreso().materias().get(0).progresoUnidades()).isEqualTo(50);
        assertThat(respuesta.progreso().recientes().get(0).unidadNombre()).isEqualTo("Matrices");
        assertThat(respuesta.planId()).isEqualTo(PLAN);
    }

    // ---- Historial y viabilidad ----

    @Test
    void elHistorialSaleDeLasReplanificacionesDelUsuario() {
        List<ReplanificacionHistorialResponse> historial = List.of(
            new ReplanificacionHistorialResponse(3, LocalDateTime.of(2026, 11, 2, 9, 0), "AUTOMATICA", "DESVIO", null, 2, 1, 4, false));
        when(planService.listarReplanificaciones(USUARIO, PLAN)).thenReturn(historial);

        assertThat(servicio.obtener(USUARIO, PLAN).replanificaciones()).isEqualTo(historial);
    }

    @Test
    void laViabilidadSoloSeCalculaSiElPlanEstaActivo() {
        List<InformeObjetivoResponse> informe = List.of(informe(1, "OK", "2.0", "5.0", "0"));
        when(planService.viabilidad(USUARIO, PLAN)).thenReturn(informe);

        assertThat(servicio.obtener(USUARIO, PLAN).viabilidad()).isEqualTo(informe);

        plan.cerrar(EstadoPlan.FINALIZADO, LocalDateTime.of(2026, 11, 3, 3, 0));
        assertThat(servicio.obtener(USUARIO, PLAN).viabilidad()).isNull();
        verify(planService).viabilidad(USUARIO, PLAN); // la segunda vez no se pidio
    }

    // ---- Explicacion del estado ----

    private InformeObjetivoResponse informe(int materiaId, String estado, String necesarias, String disponibles, String faltantes) {
        return new InformeObjetivoResponse(materiaId, "Algebra", null, null, LocalDate.of(2026, 11, 20),
            new BigDecimal(necesarias), new BigDecimal(disponibles), new BigDecimal(faltantes), estado);
    }

    @Test
    void laRespuestaTraeLaExplicacionDelEstadoConMotivoYConsejo() {
        actividad(1, 3, EstadoActividad.NO_CUMPLIDA);
        when(planService.viabilidad(USUARIO, PLAN)).thenReturn(List.of(informe(1, "OK", "2.0", "5.0", "0")));

        var explicacion = servicio.obtener(USUARIO, PLAN).explicacion();

        assertThat(explicacion.motivo()).contains("Hasta hoy el plan pedía 1 h").contains("1 sesión sin cumplir");
        assertThat(explicacion.consejo()).contains("tiempo de sobra");
    }

    @Test
    void siElPlanYaNoEstaActivoLaExplicacionNoTraeConsejo() {
        actividad(1, 3, EstadoActividad.NO_CUMPLIDA);
        plan.cerrar(EstadoPlan.FINALIZADO, LocalDateTime.of(2026, 11, 3, 3, 0));

        var explicacion = servicio.obtener(USUARIO, PLAN).explicacion();

        assertThat(explicacion.motivo()).isNotBlank();
        assertThat(explicacion.consejo()).isNull();
    }

    // ---- Plan cerrado ----

    @Test
    void unPlanDescartadoSeMideHastaSuFechaDeCierre() {
        // Descartado ayer a las 09:00 locales: lo que terminaba hoy a las 11:00 nunca llego a estar vencido.
        actividad(1, 4, EstadoActividad.PENDIENTE);
        plan.cerrar(EstadoPlan.DESCARTADO, LocalDateTime.of(2026, 11, 3, 12, 0));

        assertThat(servicio.obtener(USUARIO, PLAN).progreso().general().nivel()).isEqualTo(Nivel.SIN_VENCIDAS);
    }

    @Test
    void noSeEscribeNada() {
        actividad(1, 3, EstadoActividad.NO_CUMPLIDA);

        servicio.obtener(USUARIO, PLAN);

        verify(planRepository, never()).save(any());
    }
}
