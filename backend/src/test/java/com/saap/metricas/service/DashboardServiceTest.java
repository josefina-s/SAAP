package com.saap.metricas.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.TipoEvaluacion;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.estudio.model.ModoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.excepcion.PeriodoInvalidoException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests de CU-09 (dashboard) con repositorios simulados.
// "Ahora" es lunes 26/10/2026 a las 09:00 de Buenos Aires (12:00 UTC).
// Buenos Aires es UTC-3, asi que 21:00 UTC son las 18:00 locales.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DashboardServiceTest {

    private static final Integer USUARIO = 1;

    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private SesionEstudioRepository sesionRepository;
    @Mock
    private ActividadPlanificadaRepository actividadRepository;

    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);
    private DashboardService servicio;

    private Materia algebra;
    private Materia fisica;
    private Materia historiaArchivada;
    private Materia quimicaAprobada;

    @BeforeEach
    void preparar() {
        servicio = new DashboardService(materiaRepository, sesionRepository, actividadRepository, reloj);

        algebra = materia(1, "Algebra");
        fisica = materia(2, "Fisica");
        historiaArchivada = materia(3, "Historia");
        historiaArchivada.setArchivada(true);
        quimicaAprobada = materia(4, "Quimica");
        quimicaAprobada.setEstado(EstadoMateria.APROBADA);
        quimicaAprobada.setNotaFinal(BigDecimal.valueOf(8));

        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(algebra, fisica, historiaArchivada, quimicaAprobada));
    }

    // ---- helpers ----------------------------------------------------------

    private Materia materia(int id, String nombre) {
        Materia materia = new Materia(USUARIO, nombre, null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(materia, "id", id);
        return materia;
    }

    private void agregarUnidad(Materia materia, int id, String nombre, int orden, int progreso) {
        Unidad unidad = new Unidad(nombre, (short) orden);
        ReflectionTestUtils.setField(unidad, "id", id);
        unidad.setProgreso((short) progreso);
        materia.agregarUnidad(unidad);
    }

    private void agregarEvaluacion(Materia materia, int id, String titulo, LocalDate fecha, Integer nota) {
        Evaluacion evaluacion = new Evaluacion(TipoEvaluacion.PARCIAL, titulo, fecha, (short) 5);
        ReflectionTestUtils.setField(evaluacion, "id", id);
        if (nota != null) {
            evaluacion.setNota(BigDecimal.valueOf(nota));
        }
        materia.agregarEvaluacion(evaluacion);
    }

    // Sesion cerrada que empezo en el instante UTC indicado.
    private SesionEstudio sesion(int materiaId, String inicioUtc, int minutos, Integer valoracion) {
        LocalDateTime inicio = LocalDateTime.parse(inicioUtc);
        return SesionEstudio.manual(materiaId, inicio, inicio.plusMinutes(minutos), minutos, null, null,
            valoracion == null ? null : valoracion.shortValue());
    }

    private void sesionesDevueltas(SesionEstudio... sesiones) {
        when(sesionRepository.findByMateriaIdInAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(any(), any(), any()))
            .thenReturn(List.of(sesiones));
    }

    private ActividadPlanificada actividad(int materiaId, String inicioUtc, int minutos, EstadoActividad estado, EstadoPlan estadoPlan) {
        PlanEstudio plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN, LocalDateTime.of(2026, 10, 1, 12, 0),
            LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 30));
        plan.setEstado(estadoPlan);
        LocalDateTime inicio = LocalDateTime.parse(inicioUtc);
        ActividadPlanificada actividad = new ActividadPlanificada(materiaId, null, null, inicio, inicio.plusMinutes(minutos), (short) 3);
        actividad.setEstado(estado);
        plan.agregarActividad(actividad);
        return actividad;
    }

    private void actividadesDevueltas(ActividadPlanificada... actividades) {
        when(actividadRepository.findByPlanUsuarioIdAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(eq(USUARIO), any(), any()))
            .thenReturn(List.of(actividades));
    }

    private LocalDate dia(int mes, int diaDelMes) {
        return LocalDate.of(2026, mes, diaDelMes);
    }

    // ---- periodo ----------------------------------------------------------

    @Test
    void sinFechasSeUsanLosUltimos30DiasHastaHoy() {
        DashboardResponse dashboard = servicio.obtener(USUARIO, null, null, null);

        assertThat(dashboard.hasta()).isEqualTo(dia(10, 26));
        assertThat(dashboard.desde()).isEqualTo(dia(9, 27));
        assertThat(dashboard.horas().porDia()).hasSize(30);
    }

    @Test
    void siSoloSeIndicaHastaElPeriodoSonLos30DiasAnteriores() {
        DashboardResponse dashboard = servicio.obtener(USUARIO, null, dia(10, 10), null);

        assertThat(dashboard.hasta()).isEqualTo(dia(10, 10));
        assertThat(dashboard.desde()).isEqualTo(dia(9, 11));
    }

    @Test
    void unPeriodoConDesdePosteriorAHastaSeRechaza() {
        assertThatThrownBy(() -> servicio.obtener(USUARIO, dia(10, 20), dia(10, 10), null))
            .isInstanceOf(PeriodoInvalidoException.class);
    }

    @Test
    void unPeriodoDeMasDeUnAnioSeRechaza() {
        assertThatThrownBy(() -> servicio.obtener(USUARIO, dia(1, 1), LocalDate.of(2027, 1, 5), null))
            .isInstanceOf(PeriodoInvalidoException.class);
    }

    @Test
    void elPeriodoSeConsultaEnUtcComoDiasDeBuenosAires() {
        servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), null);

        ArgumentCaptor<LocalDateTime> desde = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> hasta = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(sesionRepository).findByMateriaIdInAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(any(), desde.capture(), hasta.capture());
        // el 19/10 a las 00:00 de Buenos Aires son las 03:00 UTC; el periodo termina al empezar el 27/10
        assertThat(desde.getValue()).isEqualTo(LocalDateTime.of(2026, 10, 19, 3, 0));
        assertThat(hasta.getValue()).isEqualTo(LocalDateTime.of(2026, 10, 27, 3, 0));
    }

    // ---- sin datos (E1) ---------------------------------------------------

    @Test
    void sinSesionesNiPlanNiNotasTodoVieneEnCeroYVacio() {
        DashboardResponse dashboard = servicio.obtener(USUARIO, null, null, null);

        assertThat(dashboard.horas().minutosTotales()).isZero();
        assertThat(dashboard.horas().sesiones()).isZero();
        assertThat(dashboard.horas().valoracionPromedio()).isNull();
        assertThat(dashboard.horas().porMateria()).isEmpty();
        assertThat(dashboard.cumplimiento().porcentaje()).isNull();
        assertThat(dashboard.notas().evaluacionesConNota()).isZero();
        assertThat(dashboard.notas().promedioEvaluaciones()).isNull();
        assertThat(dashboard.notas().evolucion()).isEmpty();
    }

    // ---- horas estudiadas -------------------------------------------------

    @Test
    void lasHorasSeAgrupanPorMateriaDiaSemanaYMes() {
        sesionesDevueltas(
            sesion(1, "2026-10-20T22:00:00", 60, 4),   // martes 20, 19:00
            sesion(1, "2026-10-21T21:00:00", 30, 5),   // miercoles 21
            sesion(2, "2026-10-21T23:00:00", 90, null), // miercoles 21, sin valorar
            sesion(2, "2026-10-26T12:00:00", 45, 3));  // lunes 26

        DashboardResponse.Horas horas = servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), null).horas();

        assertThat(horas.minutosTotales()).isEqualTo(225);
        assertThat(horas.sesiones()).isEqualTo(4);
        assertThat(horas.diasConEstudio()).isEqualTo(3);
        assertThat(horas.valoracionPromedio()).isEqualByComparingTo("4.0"); // (4 + 5 + 3) / 3: la sin valorar no cuenta

        // por materia, de mas a menos
        assertThat(horas.porMateria()).extracting(DashboardResponse.MinutosPorMateria::materiaNombre).containsExactly("Fisica", "Algebra");
        assertThat(horas.porMateria().get(0).minutos()).isEqualTo(135);
        assertThat(horas.porMateria().get(0).sesiones()).isEqualTo(2);

        // por dia: un punto por cada dia, con 0 donde no se estudio
        assertThat(horas.porDia()).hasSize(8);
        assertThat(horas.porDia().get(1)).isEqualTo(new DashboardResponse.Punto(dia(10, 20), 60));
        assertThat(horas.porDia().get(2)).isEqualTo(new DashboardResponse.Punto(dia(10, 21), 120));
        assertThat(horas.porDia().get(3).minutos()).isZero();
        assertThat(horas.porDia().get(7)).isEqualTo(new DashboardResponse.Punto(dia(10, 26), 45));

        // por semana (identificada por su lunes) y por mes
        assertThat(horas.porSemana()).containsExactly(
            new DashboardResponse.Punto(dia(10, 19), 180),
            new DashboardResponse.Punto(dia(10, 26), 45));
        assertThat(horas.porMes()).containsExactly(new DashboardResponse.Punto(dia(10, 1), 225));
    }

    @Test
    void unaSesionDeMadrugadaUtcCuentaEnElDiaLocalAnterior() {
        // 02:30 UTC del lunes 26 son las 23:30 del domingo 25 en Buenos Aires
        sesionesDevueltas(sesion(1, "2026-10-26T02:30:00", 60, 4));

        DashboardResponse.Horas horas = servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), null).horas();

        assertThat(horas.porDia().get(6)).isEqualTo(new DashboardResponse.Punto(dia(10, 25), 60));
        assertThat(horas.porDia().get(7).minutos()).isZero();
        assertThat(horas.porSemana().get(0).minutos()).isEqualTo(60); // todavia es la semana del 19
    }

    @Test
    void lasSemanasYLosMesesCubrenTodoElPeriodoAunqueNoHayaEstudio() {
        DashboardResponse.Horas horas = servicio.obtener(USUARIO, dia(9, 28), dia(11, 3), null).horas();

        assertThat(horas.porSemana()).extracting(DashboardResponse.Punto::fecha)
            .containsExactly(dia(9, 28), dia(10, 5), dia(10, 12), dia(10, 19), dia(10, 26), dia(11, 2));
        assertThat(horas.porMes()).extracting(DashboardResponse.Punto::fecha).containsExactly(dia(9, 1), dia(10, 1), dia(11, 1));
    }

    @Test
    void unaSesionEnCursoNoCuentaComoEstudiado() {
        SesionEstudio enCurso = SesionEstudio.iniciar(1, null, ModoSesion.ESTUDIO, null, LocalDateTime.parse("2026-10-26T11:00:00"));
        sesionesDevueltas(enCurso, sesion(1, "2026-10-25T15:00:00", 40, 4));

        DashboardResponse.Horas horas = servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), null).horas();

        assertThat(horas.sesiones()).isEqualTo(1);
        assertThat(horas.minutosTotales()).isEqualTo(40);
    }

    // ---- filtro por materia ---------------------------------------------------

    @Test
    void conFiltroDeMateriaSoloSeConsultaEsaMateria() {
        DashboardResponse dashboard = servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), 2);

        ArgumentCaptor<Collection<Integer>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(sesionRepository).findByMateriaIdInAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(ids.capture(), any(), any());
        assertThat(ids.getValue()).containsExactly(2);
        assertThat(dashboard.materiaId()).isEqualTo(2);
        assertThat(dashboard.progreso()).extracting(DashboardResponse.ProgresoMateria::materiaNombre).containsExactly("Fisica");
    }

    @Test
    void unaMateriaDeOtroUsuarioSeRechaza() {
        assertThatThrownBy(() -> servicio.obtener(USUARIO, null, null, 99)).isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void elFiltroDeMateriaTambienAplicaAlPlan() {
        actividadesDevueltas(
            actividad(1, "2026-10-20T21:00:00", 120, EstadoActividad.CUMPLIDA, EstadoPlan.ACTIVO),
            actividad(2, "2026-10-21T21:00:00", 60, EstadoActividad.NO_CUMPLIDA, EstadoPlan.ACTIVO));

        DashboardResponse.Cumplimiento cumplimiento = servicio.obtener(USUARIO, dia(10, 19), dia(10, 26), 1).cumplimiento();

        assertThat(cumplimiento.cumplidas()).isEqualTo(1);
        assertThat(cumplimiento.noCumplidas()).isZero();
        assertThat(cumplimiento.porcentaje()).isEqualTo(100);
    }

    // ---- progreso por materia ---------------------------------------------------

    @Test
    void elProgresoPromediaLasUnidadesYOmiteMateriasArchivadasOCerradas() {
        agregarUnidad(algebra, 11, "Limites", 1, 60);
        agregarUnidad(algebra, 12, "Derivadas", 2, 0);
        agregarUnidad(historiaArchivada, 31, "Siglo XIX", 1, 100);

        List<DashboardResponse.ProgresoMateria> progreso = servicio.obtener(USUARIO, null, null, null).progreso();

        // Fisica (sin unidades) y Algebra; no aparecen Historia (archivada) ni Quimica (aprobada)
        assertThat(progreso).extracting(DashboardResponse.ProgresoMateria::materiaNombre).containsExactly("Algebra", "Fisica");
        assertThat(progreso.get(0).progresoPromedio()).isEqualTo(30);
        assertThat(progreso.get(0).unidades()).extracting(DashboardResponse.ProgresoUnidad::nombre).containsExactly("Limites", "Derivadas");
        assertThat(progreso.get(1).progresoPromedio()).isNull(); // sin unidades cargadas
    }

    @Test
    void conFiltroSeMuestraLaMateriaPedidaAunqueEsteCerrada() {
        agregarUnidad(quimicaAprobada, 41, "Atomos", 1, 100);

        List<DashboardResponse.ProgresoMateria> progreso = servicio.obtener(USUARIO, null, null, 4).progreso();

        assertThat(progreso).hasSize(1);
        assertThat(progreso.get(0).progresoPromedio()).isEqualTo(100);
    }

    // ---- cumplimiento del plan ------------------------------------------------

    @Test
    void elCumplimientoComparaLoPlanificadoConLoRealizado() {
        actividadesDevueltas(
            actividad(1, "2026-10-20T21:00:00", 120, EstadoActividad.CUMPLIDA, EstadoPlan.ACTIVO),
            actividad(1, "2026-10-21T21:00:00", 60, EstadoActividad.NO_CUMPLIDA, EstadoPlan.ACTIVO),
            actividad(1, "2026-10-22T21:00:00", 60, EstadoActividad.PENDIENTE, EstadoPlan.ACTIVO),     // ya paso: no se estudio
            actividad(1, "2026-10-28T21:00:00", 120, EstadoActividad.PENDIENTE, EstadoPlan.ACTIVO),    // todavia no llego
            actividad(1, "2026-10-23T21:00:00", 60, EstadoActividad.REPROGRAMADA, EstadoPlan.ACTIVO),  // se movio
            actividad(1, "2026-10-24T21:00:00", 60, EstadoActividad.PENDIENTE, EstadoPlan.REEMPLAZADO), // plan reemplazado: obsoleta
            actividad(1, "2026-10-19T21:00:00", 30, EstadoActividad.CUMPLIDA, EstadoPlan.REEMPLAZADO)); // historial: cuenta
        sesionesDevueltas(sesion(1, "2026-10-20T22:00:00", 100, 4));

        DashboardResponse.Cumplimiento cumplimiento = servicio.obtener(USUARIO, dia(10, 19), dia(11, 1), null).cumplimiento();

        assertThat(cumplimiento.cumplidas()).isEqualTo(2);
        assertThat(cumplimiento.noCumplidas()).isEqualTo(2);
        assertThat(cumplimiento.pendientes()).isEqualTo(1);
        assertThat(cumplimiento.reprogramadas()).isEqualTo(1);
        assertThat(cumplimiento.porcentaje()).isEqualTo(50);
        assertThat(cumplimiento.minutosPlanificados()).isEqualTo(270); // 120 + 60 + 60 + 30
        assertThat(cumplimiento.minutosCumplidos()).isEqualTo(150);
        assertThat(cumplimiento.minutosEstudiados()).isEqualTo(100);
        // por semana: lo planificado que ya vencio contra lo estudiado
        assertThat(cumplimiento.porSemana()).containsExactly(
            new DashboardResponse.PuntoCumplimiento(dia(10, 19), 270, 100),
            new DashboardResponse.PuntoCumplimiento(dia(10, 26), 0, 0));
    }

    @Test
    void sinActividadesVencidasNoHayPorcentajeDeCumplimiento() {
        actividadesDevueltas(actividad(1, "2026-10-28T21:00:00", 120, EstadoActividad.PENDIENTE, EstadoPlan.ACTIVO));

        DashboardResponse.Cumplimiento cumplimiento = servicio.obtener(USUARIO, dia(10, 19), dia(11, 1), null).cumplimiento();

        assertThat(cumplimiento.pendientes()).isEqualTo(1);
        assertThat(cumplimiento.porcentaje()).isNull();
    }

    // ---- notas --------------------------------------------------------------------

    @Test
    void lasNotasSePromedianDentroDelPeriodoYLosFinalesAparteDelPeriodo() {
        agregarEvaluacion(algebra, 101, "Parcial 1", dia(10, 10), 7);
        agregarEvaluacion(algebra, 102, "Final", dia(8, 15), 9);      // fuera del periodo por defecto
        agregarEvaluacion(algebra, 103, "Parcial 2", dia(10, 20), 5);
        agregarEvaluacion(algebra, 104, "TP", dia(10, 22), null);      // sin nota: todavia no se rindio
        agregarEvaluacion(fisica, 201, "Parcial", dia(10, 15), 8);

        DashboardResponse.Notas notas = servicio.obtener(USUARIO, null, null, null).notas();

        assertThat(notas.evaluacionesConNota()).isEqualTo(3);
        assertThat(notas.evolucion()).extracting(DashboardResponse.NotaEvaluacion::titulo).containsExactly("Parcial 1", "Parcial", "Parcial 2");
        assertThat(notas.promedioEvaluaciones()).isEqualByComparingTo("6.67");
        assertThat(notas.porMateria()).extracting(DashboardResponse.PromedioMateria::materiaNombre).containsExactly("Algebra", "Fisica");
        assertThat(notas.porMateria().get(0).promedio()).isEqualByComparingTo("6.00");
        assertThat(notas.porMateria().get(0).evaluaciones()).isEqualTo(2);
        assertThat(notas.promedioFinales()).isEqualByComparingTo("8.00");
        assertThat(notas.materiasAprobadas()).isEqualTo(1);
        assertThat(notas.materiasDesaprobadas()).isZero();
    }
}
