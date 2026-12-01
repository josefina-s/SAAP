package com.saap.planificacion.service;

import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.TipoEvaluacion;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.ModoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.dto.ActividadResponse;
import com.saap.planificacion.dto.EventoPlanRequest;
import com.saap.planificacion.dto.PlanRequest;
import com.saap.planificacion.dto.PlanResponse;
import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.SeleccionMateriaRequest;
import com.saap.planificacion.dto.ReplanificacionResponse;
import com.saap.planificacion.excepcion.ActividadNoEncontradaException;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.excepcion.SolicitudPlanInvalidaException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.BloqueDisponibilidad;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.motor.ConfiguracionMotor;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.model.AlcancePlan;
import com.saap.planificacion.model.PlanEstudio;
import com.saap.planificacion.model.PlanUnidad;
import com.saap.planificacion.motor.TipoActividad;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import com.saap.planificacion.repository.BloqueDisponibilidadRepository;
import com.saap.planificacion.repository.PlanEstudioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mockito.InOrder;
import com.saap.planificacion.model.MotivoReplanificacion;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.model.RegistroReplanificacion;
import com.saap.planificacion.repository.RegistroReplanificacionRepository;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Tests de CU-03 y CU-04 a nivel servicio, con repositorios simulados.
// "Ahora" es lunes 26/10/2026 a las 09:00 de Buenos Aires (12:00 UTC).
// La unidad 11 (4,5 h estimadas, dificultad 3, sin progreso) necesita 300 minutos y se
// estudia antes de su parcial del lunes 2/11. La disponibilidad es de
// 18:00 a 20:00 todos los dias; 18:00 en Buenos Aires son las 21:00 UTC.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PlanServiceTest {

    private static final Integer USUARIO = 1;
    // Con 4,5 h estimadas y dificultad 3 (x1,1), cada unidad necesita 300 minutos.
    private static final BigDecimal HORAS_UNIDAD = new BigDecimal("4.5");

    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private BloqueDisponibilidadRepository bloqueRepository;
    @Mock
    private PlanEstudioRepository planRepository;
    @Mock
    private SesionEstudioRepository sesionRepository;
    @Mock
    private ActividadPlanificadaRepository actividadRepository;
    @Mock
    private PlatformTransactionManager gestorTransacciones;
    @Mock
    private RegistroReplanificacionRepository registroRepository;
    @Mock
    private jakarta.persistence.EntityManager entityManager;

    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);
    private final List<BloqueDisponibilidad> bloques = new ArrayList<>();
    private final List<SesionEstudio> sesiones = new ArrayList<>();
    private PlanService servicio;
    private Materia algebra;
    private Materia fisica;

    @BeforeEach
    void preparar() {
        servicio = new PlanService(materiaRepository, bloqueRepository, planRepository, sesionRepository, actividadRepository, registroRepository, reloj, ConfiguracionMotor.porDefecto(), gestorTransacciones, entityManager);

        Materia materia = new Materia(USUARIO, "Algebra", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(materia, "id", 1);
        Unidad unidad = new Unidad("Matrices", (short) 1, HORAS_UNIDAD);
        ReflectionTestUtils.setField(unidad, "id", 11);
        materia.agregarUnidad(unidad);
        Evaluacion parcial = new Evaluacion(TipoEvaluacion.PARCIAL, "Parcial 1", LocalDate.of(2026, 11, 2), (short) 5);
        ReflectionTestUtils.setField(parcial, "id", 101);
        materia.agregarEvaluacion(parcial);
        algebra = materia;

        when(materiaRepository.findByUsuarioIdAndArchivada(USUARIO, false)).thenReturn(List.of(materia));
        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(materia));

        for (int dia = 1; dia <= 7; dia++) {
            bloques.add(BloqueDisponibilidad.recurrente(USUARIO, (short) dia, LocalTime.of(18, 0), LocalTime.of(20, 0), true));
        }
        when(bloqueRepository.findByUsuarioId(USUARIO)).thenReturn(bloques);

        when(sesionRepository.findByMateriaIdInAndEstadoIn(any(), any())).thenAnswer(i -> sesiones);

        when(planRepository.save(any(PlanEstudio.class))).thenAnswer(i -> i.getArgument(0));
        when(planRepository.saveAndFlush(any(PlanEstudio.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ---- helpers ----------------------------------------------------------

    private PlanRequest pedido(String tipo) {
        return new PlanRequest(tipo);
    }

    private int minutos(List<ActividadResponse> actividades) {
        return actividades.stream()
            .mapToInt(a -> (int) java.time.Duration.between(a.fechaInicio(), a.fechaFin()).toMinutes())
            .sum();
    }

    // Actividad guardada (en UTC) a las 18:00 de Buenos Aires del dia indicado.
    private ActividadPlanificada actividad(int id, int dia, int mes, int minutosDuracion, EstadoActividad estado) {
        LocalDateTime inicioUtc = LocalDateTime.of(2026, mes, dia, 21, 0);
        ActividadPlanificada actividad = new ActividadPlanificada(1, 11, 101, inicioUtc, inicioUtc.plusMinutes(minutosDuracion), (short) 3);
        ReflectionTestUtils.setField(actividad, "id", id);
        actividad.setEstado(estado);
        return actividad;
    }

    // Plan activo con las actividades dadas.
    private PlanEstudio planActivo(ActividadPlanificada... actividades) {
        PlanEstudio plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN,
            LocalDateTime.of(2026, 10, 25, 12, 0), LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 28));
        ReflectionTestUtils.setField(plan, "id", 7);
        for (ActividadPlanificada actividad : actividades) {
            plan.agregarActividad(actividad);
        }
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        when(planRepository.buscarParaModificar(7, USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        when(planRepository.findByIdAndUsuarioIdAndEstado(7, USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        return plan;
    }

    // Plan activo con exactamente el cronograma que el motor propone hoy (pendiente todo).
    private PlanEstudio planActivoDelMotor() {
        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));
        List<ActividadPlanificada> guardadas = new ArrayList<>();
        int id = 1;
        for (ActividadResponse a : propuesta.actividades()) {
            ActividadPlanificada actividad = new ActividadPlanificada(
                a.materiaId(), a.unidadId(), a.evaluacionId(),
                ZonaHoraria.aUtc(a.fechaInicio()), ZonaHoraria.aUtc(a.fechaFin()), (short) a.prioridad(),
                TipoActividad.valueOf(a.tipo()), a.motivo());
            ReflectionTestUtils.setField(actividad, "id", id++);
            guardadas.add(actividad);
        }
        return planActivo(guardadas.toArray(new ActividadPlanificada[0]));
    }

    private void bloquearElMartes27() {
        bloques.add(BloqueDisponibilidad.excepcion(USUARIO, LocalDate.of(2026, 10, 27), LocalTime.of(0, 0), LocalTime.of(23, 59), false));
    }

    // ---- CU-03 ------------------------------------------------------------

    @Test
    void generarDevuelveLaPropuestaEnHoraLocalYNoGuardaNada() {
        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));

        assertThat(minutos(propuesta.actividades())).isEqualTo(300);
        assertThat(propuesta.sobrecargas()).isEmpty();
        assertThat(propuesta.actividades().get(0).fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 18, 0));
        assertThat(propuesta.actividades().get(0).materiaNombre()).isEqualTo("Algebra");
        assertThat(propuesta.actividades().get(0).unidadNombre()).isEqualTo("Matrices");
        assertThat(propuesta.objetivoHorasDiarias()).isEqualByComparingTo("0.71"); // 5 h repartidas en 7 dias
        verify(planRepository, never()).save(any());
    }

    @Test
    void generarSinMateriasPideCargarlasE2() {
        when(materiaRepository.findByUsuarioIdAndArchivada(USUARIO, false)).thenReturn(List.of());

        assertThatThrownBy(() -> servicio.generar(USUARIO, pedido("POR_EXAMEN")))
            .isInstanceOf(InformacionInsuficienteException.class)
            .hasMessageContaining("materia");
    }

    @Test
    void generarSinDisponibilidadPideDefinirlaE2() {
        bloques.clear();

        assertThatThrownBy(() -> servicio.generar(USUARIO, pedido("POR_EXAMEN")))
            .isInstanceOf(InformacionInsuficienteException.class)
            .hasMessageContaining("disponibilidad");
    }

    @Test
    void generarConUnTipoDesconocidoSeRechaza() {
        assertThatThrownBy(() -> servicio.generar(USUARIO, pedido("OTRO")))
            .isInstanceOf(SolicitudPlanInvalidaException.class);
    }

    @Test
    void confirmarGuardaElPlanActivoConLasActividadesEnUtc() {
        PlanResponse plan = servicio.confirmar(USUARIO, pedido("POR_EXAMEN"));

        ArgumentCaptor<PlanEstudio> guardado = ArgumentCaptor.forClass(PlanEstudio.class);
        verify(planRepository).save(guardado.capture());
        assertThat(guardado.getValue().getEstado()).isEqualTo(EstadoPlan.ACTIVO);
        assertThat(guardado.getValue().getActividades()).hasSize(7); // un poco cada dia hasta el parcial
        // 18:00 de Buenos Aires se guarda como 21:00 UTC
        assertThat(guardado.getValue().getActividades().get(0).getFechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 21, 0));
        assertThat(guardado.getValue().getFechaFin()).isEqualTo(LocalDate.of(2026, 11, 1));
        // y se devuelve en hora local
        assertThat(plan.actividades().get(0).fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 18, 0));
        assertThat(plan.objetivoHorasSemanales()).isEqualByComparingTo("5.00");
    }

    @Test
    void confirmarUnPlanNuevoReemplazaAlActivo() {
        PlanEstudio anterior = planActivoDelMotor();

        servicio.confirmar(USUARIO, pedido("APRENDIZAJE"));

        assertThat(anterior.getEstado()).isEqualTo(EstadoPlan.REEMPLAZADO);
        verify(planRepository).saveAndFlush(anterior);
    }

    @Test
    void sinPlanActivoObtenerActivoFalla() {
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.obtenerActivo(USUARIO)).isInstanceOf(PlanNoEncontradoException.class);
    }

    // ---- CU-04 ------------------------------------------------------------

    @Test
    void unaSesionNoCumplidaQuedaRegistradaYSeVuelveAUbicar() {
        PlanEstudio plan = planActivoDelMotor();

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("SESION_NO_CUMPLIDA", 1));

        assertThat(plan.getActividades().get(0).getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        // Los 300 minutos siguen pendientes: la sesion del lunes se ubica de nuevo ese mismo dia.
        assertThat(minutos(replan.actividades())).isEqualTo(300);
        assertThat(replan.agregadas()).hasSize(1);
        assertThat(replan.agregadas().get(0).fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 18, 0));
        assertThat(replan.eliminadas()).isEmpty();
        assertThat(replan.sinCambios()).isEqualTo(6); // las otras seis sesiones siguen igual
    }

    @Test
    void unaExcepcionDeDisponibilidadMuestraQueSesionesSeMueven() {
        planActivoDelMotor();
        bloquearElMartes27();

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        // la sesion del martes 27 desaparece y el trabajo se reparte en los demas dias
        assertThat(replan.eliminadas()).anyMatch(a -> a.fechaInicio().getDayOfMonth() == 27);
        assertThat(replan.agregadas()).noneMatch(a -> a.fechaInicio().getDayOfMonth() == 27);
        assertThat(replan.actividades()).noneMatch(a -> a.fechaInicio().getDayOfMonth() == 27);
        assertThat(minutos(replan.actividades())).isEqualTo(300);
    }

    @Test
    void proponerReplanificacionNoCambiaElPlanSalvoElDesvio() {
        PlanEstudio plan = planActivoDelMotor();
        bloquearElMartes27();

        servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(plan.getActividades()).hasSize(7);
        assertThat(plan.getActividades()).allMatch(a -> a.getEstado() == EstadoActividad.PENDIENTE);
    }

    @Test
    void actualizarReprogramaLoQueCambiaYMarcaLoVencidoComoNoCumplido() {
        PlanEstudio plan = planActivoDelMotor();
        int cantidadOriginal = plan.getActividades().size();
        // una sesion del viernes anterior que quedo sin hacer
        ActividadPlanificada vencida = actividad(99, 24, 10, 120, EstadoActividad.PENDIENTE);
        plan.agregarActividad(vencida);
        bloquearElMartes27();

        PlanResponse actualizado = servicio.actualizar(USUARIO, 7);

        assertThat(vencida.getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        assertThat(estadoDelDia(plan, 27)).isEqualTo(EstadoActividad.REPROGRAMADA); // la del martes ya no se puede hacer
        assertThat(plan.getActividades().size()).isGreaterThan(cantidadOriginal + 1); // aparecen sesiones nuevas
        // lo que queda vigente (pendiente) sigue sumando los 300 minutos y evita el martes
        List<ActividadResponse> vigentes = actualizado.actividades().stream().filter(a -> a.estado().equals("PENDIENTE")).toList();
        assertThat(minutos(vigentes)).isEqualTo(300);
        assertThat(vigentes).noneMatch(a -> a.fechaInicio().getDayOfMonth() == 27);
        assertThat(plan.getFechaFin()).isEqualTo(LocalDate.of(2026, 11, 1));
    }

    @Test
    void alReplanificarSeDescuentanLasSesionesRealesDeLaUnidad() {
        planActivo();
        sesionManual(1, 11, 120);

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(minutos(replan.actividades())).isEqualTo(180); // 300 - 120 estudiados
    }

    @Test
    void unaActividadInexistenteSeRechaza() {
        planActivoDelMotor();

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("SESION_NO_CUMPLIDA", 999)))
            .isInstanceOf(ActividadNoEncontradaException.class);
    }

    @Test
    void unaSesionNoCumplidaSinActividadSeRechaza() {
        planActivoDelMotor();

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("SESION_NO_CUMPLIDA", null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class);
    }

    @Test
    void unEventoDesconocidoSeRechaza() {
        planActivoDelMotor();

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("OTRO", null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class);
    }

    @Test
    void sinPlanActivoNoSePuedeReplanificar() {
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null)))
            .isInstanceOf(PlanNoEncontradoException.class);
    }

    @Test
    void unPlanDeOtroUsuarioNoSePuedeActualizar() {
        // el repositorio filtra por usuario: para el usuario 2 el plan 7 no existe
        when(planRepository.buscarParaModificar(7, 2, EstadoPlan.ACTIVO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.actualizar(2, 7)).isInstanceOf(PlanNoEncontradoException.class);
    }

    @Test
    void alReplanificarConSobrecargaSeInformaElFaltante() {
        planActivoDelMotor();
        // el parcial es el 2/11, pero el estudiante bloquea casi toda la semana
        for (int dia = 27; dia <= 31; dia++) {
            bloques.add(BloqueDisponibilidad.excepcion(USUARIO, LocalDate.of(2026, 10, dia), LocalTime.of(0, 0), LocalTime.of(23, 59), false));
        }

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        // quedan lunes 26 y domingo 1/11: 4 horas de las 5 necesarias
        assertThat(minutos(replan.actividades())).isEqualTo(240);
        assertThat(replan.sobrecargas()).hasSize(1);
        assertThat(replan.sobrecargas().get(0).faltanteMinutos()).isEqualTo(60);
    }

    private EstadoActividad estadoDelDia(PlanEstudio plan, int diaUtc) {
        return plan.getActividades().stream()
            .filter(a -> a.getFechaInicio().getDayOfMonth() == diaUtc)
            .findFirst().get().getEstado();
    }

    // ---- Plan personalizado -----------------------------------------------

    // Agrega Fisica (materia 2, unidades 21 y 22, parcial 102 el mismo 2/11) y la deja
    // junto con Algebra entre las materias del estudiante.
    private void agregarFisica() {
        fisica = new Materia(USUARIO, "Fisica", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(fisica, "id", 2);
        Unidad cinematica = new Unidad("Cinematica", (short) 1, HORAS_UNIDAD);
        ReflectionTestUtils.setField(cinematica, "id", 21);
        fisica.agregarUnidad(cinematica);
        Unidad dinamica = new Unidad("Dinamica", (short) 2, HORAS_UNIDAD);
        ReflectionTestUtils.setField(dinamica, "id", 22);
        fisica.agregarUnidad(dinamica);
        Evaluacion parcial = new Evaluacion(TipoEvaluacion.PARCIAL, "Parcial Fisica", LocalDate.of(2026, 11, 2), (short) 5);
        ReflectionTestUtils.setField(parcial, "id", 102);
        fisica.agregarEvaluacion(parcial);
        when(materiaRepository.findByUsuarioIdAndArchivada(USUARIO, false)).thenReturn(List.of(algebra, fisica));
        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(algebra, fisica));
    }

    // Plan personalizado con un unico tipo para todo el plan.
    private PlanRequest personalizado(String tipo, SeleccionMateriaRequest... materias) {
        return new PlanRequest(tipo, "PERSONALIZADO", List.of(materias));
    }

    @Test
    void elPlanPersonalizadoIncluyeSoloLasMateriasElegidas() {
        agregarFisica();

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO,
            personalizado("APRENDIZAJE", new SeleccionMateriaRequest(2, List.of(21, 22))));

        assertThat(propuesta.alcance()).isEqualTo("PERSONALIZADO");
        assertThat(propuesta.tipo()).isEqualTo("APRENDIZAJE");
        assertThat(propuesta.actividades()).isNotEmpty();
        assertThat(propuesta.actividades()).allMatch(a -> a.materiaId() == 2);
        assertThat(propuesta.seleccion()).hasSize(1);
        assertThat(propuesta.seleccion().get(0).materiaNombre()).isEqualTo("Fisica");
        assertThat(propuesta.seleccion().get(0).unidades()).extracting("nombre").containsExactly("Cinematica", "Dinamica");
    }

    @Test
    void elPlanPersonalizadoIncluyeSoloLosTemasElegidos() {
        agregarFisica();

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO,
            personalizado("POR_EXAMEN", new SeleccionMateriaRequest(2, List.of(22))));

        assertThat(propuesta.actividades()).allMatch(a -> Integer.valueOf(22).equals(a.unidadId()));
        // un tema de dificultad 3 sin progreso: 300 minutos
        assertThat(minutos(propuesta.actividades())).isEqualTo(300);
    }

    @Test
    void sinLaListaDeTemasEntranTodosLosDeLaMateria() {
        agregarFisica();

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO,
            personalizado("POR_EXAMEN", new SeleccionMateriaRequest(2, null)));

        assertThat(propuesta.seleccion().get(0).unidades()).hasSize(2);
    }

    @Test
    void elTipoDelPlanPersonalizadoEsUnoSoloParaTodasLasMaterias() {
        agregarFisica();
        List<SeleccionMateriaRequest> ambas = List.of(
            new SeleccionMateriaRequest(1, List.of(11)), new SeleccionMateriaRequest(2, List.of(21)));

        PropuestaPlanResponse porExamen = servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", "PERSONALIZADO", ambas));
        PropuestaPlanResponse porAprendizaje = servicio.generar(USUARIO, new PlanRequest("APRENDIZAJE", "PERSONALIZADO", ambas));

        assertThat(porExamen.tipo()).isEqualTo("POR_EXAMEN");
        assertThat(porAprendizaje.tipo()).isEqualTo("APRENDIZAJE");
        assertThat(porExamen.actividades()).extracting("materiaId").contains(1, 2);
        assertThat(porAprendizaje.actividades()).isNotEmpty();
    }

    @Test
    void confirmarUnPlanPersonalizadoGuardaLoQueSeElegio() {
        agregarFisica();

        PlanResponse plan = servicio.confirmar(USUARIO,
            personalizado("APRENDIZAJE", new SeleccionMateriaRequest(2, List.of(21, 22))));

        ArgumentCaptor<PlanEstudio> guardado = ArgumentCaptor.forClass(PlanEstudio.class);
        verify(planRepository).save(guardado.capture());
        assertThat(guardado.getValue().getAlcance()).isEqualTo(AlcancePlan.PERSONALIZADO);
        assertThat(guardado.getValue().getTipo()).isEqualTo(TipoPlan.APRENDIZAJE);
        assertThat(guardado.getValue().getUnidades()).hasSize(2);
        assertThat(guardado.getValue().getUnidades()).allMatch(u -> u.getUnidadId() == 21 || u.getUnidadId() == 22);
        assertThat(plan.alcance()).isEqualTo("PERSONALIZADO");
        assertThat(plan.tipo()).isEqualTo("APRENDIZAJE");
        assertThat(plan.seleccion()).hasSize(1);
    }

    @Test
    void unPlanAutomaticoSigueIncluyendoTodoYNoGuardaSeleccion() {
        agregarFisica();

        PlanResponse plan = servicio.confirmar(USUARIO, pedido("POR_EXAMEN"));

        ArgumentCaptor<PlanEstudio> guardado = ArgumentCaptor.forClass(PlanEstudio.class);
        verify(planRepository).save(guardado.capture());
        assertThat(guardado.getValue().getAlcance()).isEqualTo(AlcancePlan.AUTOMATICO);
        assertThat(guardado.getValue().getUnidades()).isEmpty();
        assertThat(plan.tipo()).isEqualTo("POR_EXAMEN");
        assertThat(plan.seleccion()).isEmpty();
        assertThat(plan.actividades()).extracting("materiaId").contains(1, 2);
    }

    @Test
    void alReplanificarUnPlanPersonalizadoSeSigueIncluyendoSoloLoElegido() {
        agregarFisica();
        PlanEstudio plan = PlanEstudio.personalizado(USUARIO, TipoPlan.POR_EXAMEN,
            LocalDateTime.of(2026, 10, 25, 12, 0), LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 28));
        ReflectionTestUtils.setField(plan, "id", 7);
        plan.agregarUnidad(new PlanUnidad(21, null));
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(replan.tipo()).isEqualTo("POR_EXAMEN");
        assertThat(replan.actividades()).isNotEmpty();
        assertThat(replan.actividades()).allMatch(a -> a.materiaId() == 2 && Integer.valueOf(21).equals(a.unidadId()));
    }

    @Test
    void elPlanPersonalizadoSinMateriasSeRechaza() {
        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", "PERSONALIZADO", List.of())))
            .isInstanceOf(SolicitudPlanInvalidaException.class)
            .hasMessageContaining("al menos una materia");
        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", "PERSONALIZADO", null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class);
    }

    @Test
    void elPlanPersonalizadoRechazaMateriasTemasYTiposInvalidos() {
        agregarFisica();

        // materia que no es del estudiante (o no esta en curso)
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("POR_EXAMEN", new SeleccionMateriaRequest(99, null))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("no esta entre tus materias");
        // tema de otra materia
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("POR_EXAMEN", new SeleccionMateriaRequest(2, List.of(11)))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("no pertenece");
        // lista de temas vacia
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("POR_EXAMEN", new SeleccionMateriaRequest(2, List.of()))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("al menos un tema");
        // materia repetida
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("POR_EXAMEN",
            new SeleccionMateriaRequest(2, List.of(21)), new SeleccionMateriaRequest(2, List.of(22)))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("repetida");
        // tipo inventado o ausente (tambien en el plan personalizado)
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("OTRO", new SeleccionMateriaRequest(2, null))))
            .isInstanceOf(SolicitudPlanInvalidaException.class);
        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado(null, new SeleccionMateriaRequest(2, null))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("tipo de plan");
    }

    @Test
    void elModoDesconocidoYElPlanAutomaticoSinTipoSeRechazan() {
        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", "RARO", null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("Alcance");
        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest(null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("tipo de plan");
    }

    // ---- Planificador v2: evaluacion objetivo, fechas, topes, informe ---------

    // Le agrega a Fisica (materia 2) un final lejano (evaluacion 103) y una evaluacion ya vencida (104).
    private void agregarFinalYVencidaEnFisica() {
        Evaluacion fin = new Evaluacion(TipoEvaluacion.FINAL, "Final Fisica", LocalDate.of(2026, 11, 20), (short) 9);
        ReflectionTestUtils.setField(fin, "id", 103);
        fisica.agregarEvaluacion(fin);
        Evaluacion vencida = new Evaluacion(TipoEvaluacion.PARCIAL, "Parcial viejo", LocalDate.of(2026, 10, 20), (short) 3);
        ReflectionTestUtils.setField(vencida, "id", 104);
        fisica.agregarEvaluacion(vencida);
    }

    private PlanRequest examenDeFisica(Integer evaluacionId) {
        return personalizado("POR_EXAMEN", new SeleccionMateriaRequest(2, List.of(21, 22), evaluacionId));
    }

    // Confirma un plan y hace que el repositorio lo devuelva como el plan activo (para poder replanificarlo).
    private PlanEstudio confirmarYDejarActivo(PlanRequest pedido) {
        servicio.confirmar(USUARIO, pedido);
        ArgumentCaptor<PlanEstudio> guardado = ArgumentCaptor.forClass(PlanEstudio.class);
        verify(planRepository).save(guardado.capture());
        PlanEstudio plan = guardado.getValue();
        ReflectionTestUtils.setField(plan, "id", 7);
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        when(planRepository.buscarParaModificar(7, USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        when(planRepository.findByIdAndUsuarioIdAndEstado(7, USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(plan));
        return plan;
    }

    @Test
    void sePuedeElegirLaEvaluacionObjetivoDeUnaMateria() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, examenDeFisica(103));

        assertThat(propuesta.actividades()).isNotEmpty();
        assertThat(propuesta.actividades()).allMatch(a -> Integer.valueOf(103).equals(a.evaluacionId()));
        assertThat(propuesta.actividades()).allMatch(a -> a.fechaFin().toLocalDate().isBefore(LocalDate.of(2026, 11, 20)));
        assertThat(propuesta.informe()).hasSize(1);
        assertThat(propuesta.informe().get(0).evaluacionId()).isEqualTo(103);
    }

    @Test
    void sinEvaluacionElegidaSeUsaLaProximaYQuedaGuardada() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();

        PlanEstudio plan = confirmarYDejarActivo(examenDeFisica(null));

        assertThat(plan.getUnidades()).hasSize(2);
        assertThat(plan.getUnidades()).allMatch(u -> Integer.valueOf(102).equals(u.getEvaluacionId())); // la del 2/11, no la del 20/11
    }

    @Test
    void laEvaluacionDeOtraMateriaOVencidaOInexistenteSeRechaza() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();

        assertThatThrownBy(() -> servicio.generar(USUARIO, examenDeFisica(101))) // es de Algebra
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("no pertenece");
        assertThatThrownBy(() -> servicio.generar(USUARIO, examenDeFisica(999)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("no pertenece");
        assertThatThrownBy(() -> servicio.generar(USUARIO, examenDeFisica(104)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("ya pasó");
    }

    @Test
    void porAprendizajeLaEvaluacionElegidaNoSeGuarda() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();

        PlanEstudio plan = confirmarYDejarActivo(personalizado("APRENDIZAJE", new SeleccionMateriaRequest(2, List.of(21), 103)));

        assertThat(plan.getUnidades()).allMatch(u -> u.getEvaluacionId() == null);
    }

    @Test
    void lasFechasDelPedidoSeValidan() {
        LocalDate ayer = LocalDate.of(2026, 10, 25);

        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", null, ayer, null, null, null, null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("inicio");
        assertThatThrownBy(() -> servicio.generar(USUARIO, new PlanRequest("APRENDIZAJE", null, LocalDate.of(2026, 10, 30), LocalDate.of(2026, 10, 28), null, null, null)))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("fin");
        // por examen la fecha de fin no importa: se ignora
        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, new PlanRequest("POR_EXAMEN", null, null, ayer, null, null, null));
        assertThat(propuesta.actividades()).isNotEmpty();
    }

    @Test
    void lasHorasDiariasPedidasSonUnTopeYSeGuardanConElPlan() {
        PlanRequest conTope = new PlanRequest("POR_EXAMEN", null, null, null, new BigDecimal("1"), new BigDecimal("5"), null);

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, conTope);

        Map<LocalDate, Integer> porDia = new HashMap<>();
        propuesta.actividades().forEach(a -> porDia.merge(a.fechaInicio().toLocalDate(),
            (int) java.time.Duration.between(a.fechaInicio(), a.fechaFin()).toMinutes(), Integer::sum));
        assertThat(porDia.values()).allMatch(minutos -> minutos <= 60);

        PlanEstudio plan = confirmarYDejarActivo(conTope);
        assertThat(plan.getTopeHorasDiarias()).isEqualByComparingTo("1");
        assertThat(plan.getTopeHorasSemanales()).isEqualByComparingTo("5");
        assertThat(servicio.obtenerActivo(USUARIO).topeHorasDiarias()).isEqualByComparingTo("1");
    }

    @Test
    void laPropuestaTraeElInformeDeViabilidadEnHoras() {
        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));

        assertThat(propuesta.informe()).hasSize(1);
        assertThat(propuesta.informe().get(0).materiaNombre()).isEqualTo("Algebra");
        assertThat(propuesta.informe().get(0).horasNecesarias()).isEqualByComparingTo("5.00");
        assertThat(propuesta.informe().get(0).horasDisponibles()).isEqualByComparingTo("14.00"); // 7 dias x 2 h
        assertThat(propuesta.informe().get(0).horasFaltantes()).isEqualByComparingTo("0");
        assertThat(propuesta.informe().get(0).estado()).isEqualTo("OK");
        assertThat(propuesta.avisos()).isEmpty();
    }

    @Test
    void siNoAlcanzaElTiempoElInformeDiceSobrecargaConElFaltante() {
        for (int dia = 27; dia <= 31; dia++) {
            bloques.add(BloqueDisponibilidad.excepcion(USUARIO, LocalDate.of(2026, 10, dia), LocalTime.of(0, 0), LocalTime.of(23, 59), false));
        }

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));

        assertThat(propuesta.informe().get(0).estado()).isEqualTo("SOBRECARGA");
        assertThat(propuesta.informe().get(0).horasFaltantes()).isEqualByComparingTo("1.00"); // lunes 26 y domingo 1/11: 4 h de 5
        assertThat(propuesta.sobrecargas().get(0).faltanteMinutos()).isEqualTo(60);
    }

    @Test
    void unaMateriaSinEvaluacionFuturaQuedaAfueraYSeAvisa() {
        agregarFisica();
        // Fisica sin evaluaciones: se planifica solo Algebra y se avisa de Fisica
        fisica.getEvaluaciones().clear();

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));

        assertThat(propuesta.actividades()).allMatch(a -> a.materiaId() == 1);
        assertThat(propuesta.avisos()).anyMatch(aviso -> aviso.contains("Fisica") && aviso.contains("evaluación futura"));
    }

    @Test
    void siNoQuedaNadaParaPlanificarElErrorCuentaPorQue() {
        algebra.getEvaluaciones().clear();

        assertThatThrownBy(() -> servicio.generar(USUARIO, pedido("POR_EXAMEN")))
            .isInstanceOf(InformacionInsuficienteException.class)
            .hasMessageContaining("Algebra");
    }

    @Test
    void unaMateriaSinUnidadesNoSePuedeElegirEnUnPlanPersonalizado() {
        Materia historia = new Materia(USUARIO, "Historia", null, (short) 2, "2026-2C");
        ReflectionTestUtils.setField(historia, "id", 5);
        when(materiaRepository.findByUsuarioIdAndArchivada(USUARIO, false)).thenReturn(List.of(algebra, historia));

        assertThatThrownBy(() -> servicio.generar(USUARIO, personalizado("POR_EXAMEN", new SeleccionMateriaRequest(5, null))))
            .isInstanceOf(SolicitudPlanInvalidaException.class).hasMessageContaining("no tiene unidades");
    }

    @Test
    void porAprendizajeElPlanTerminaEnLaFechaPedidaYTraeMetasSemanalesYAvisos() {
        LocalDate fin = LocalDate.of(2026, 11, 15);
        PlanRequest pedido = new PlanRequest("APRENDIZAJE", null, LocalDate.of(2026, 10, 26), fin, null, null, null);

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido);

        assertThat(propuesta.fechaFin()).isEqualTo(fin);
        assertThat(propuesta.actividades()).isNotEmpty();
        assertThat(propuesta.actividades()).allMatch(a -> !a.fechaInicio().toLocalDate().isAfter(fin));
        assertThat(propuesta.actividades()).allMatch(a -> a.evaluacionId() == null);
        assertThat(propuesta.metasSemanales()).isNotEmpty();
        assertThat(propuesta.metasSemanales().get(0).materiaNombre()).isEqualTo("Algebra");
        assertThat(propuesta.metasSemanales().get(0).unidades()).extracting("nombre").contains("Matrices");
        assertThat(propuesta.avisos()).anyMatch(aviso -> aviso.contains("Parcial 1")); // el parcial del 2/11 cae dentro del periodo

        PlanResponse plan = servicio.confirmar(USUARIO, pedido);
        assertThat(plan.fechaFin()).isEqualTo(fin);
        assertThat(plan.metasSemanales()).isNotEmpty();
    }

    @Test
    void alReplanificarUnPlanPorAprendizajeSeConservaElPeriodo() {
        LocalDate fin = LocalDate.of(2026, 11, 15);
        confirmarYDejarActivo(new PlanRequest("APRENDIZAJE", null, null, fin, null, null, null));

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(replan.tipo()).isEqualTo("APRENDIZAJE");
        assertThat(replan.actividades()).isNotEmpty();
        assertThat(replan.actividades()).allMatch(a -> !a.fechaInicio().toLocalDate().isAfter(fin));
        assertThat(replan.avisos()).isNotNull();
    }

    @Test
    void alReplanificarUnPlanPersonalizadoSeConservanLaEvaluacionElegidaYLosTopes() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();
        PlanRequest pedido = new PlanRequest("POR_EXAMEN", "PERSONALIZADO", null, null, new BigDecimal("1.5"), null,
            List.of(new SeleccionMateriaRequest(2, List.of(21, 22), 103)));
        confirmarYDejarActivo(pedido);

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(replan.actividades()).isNotEmpty();
        assertThat(replan.actividades()).allMatch(a -> a.materiaId() == 2 && Integer.valueOf(103).equals(a.evaluacionId()));
        Map<LocalDate, Integer> porDia = new HashMap<>();
        replan.actividades().forEach(a -> porDia.merge(a.fechaInicio().toLocalDate(),
            (int) java.time.Duration.between(a.fechaInicio(), a.fechaFin()).toMinutes(), Integer::sum));
        assertThat(porDia.values()).allMatch(minutos -> minutos <= 90);
        assertThat(replan.informe()).hasSize(1);
    }

    // ---- Lo cumplido sale de las sesiones reales (Fase A, R2) ----------------

    // Sesion manual ya cerrada: materia, unidad (puede ser null) y minutos.
    private SesionEstudio sesionManual(int materiaId, Integer unidadId, int minutos) {
        LocalDateTime fin = LocalDateTime.of(2026, 10, 25, 15, 0);
        SesionEstudio sesion = SesionEstudio.manual(materiaId, unidadId, fin.minusMinutes(minutos), fin, minutos, null, null, (short) 3);
        sesiones.add(sesion);
        return sesion;
    }

    private int minutosDeLaReplanificacion() {
        return minutos(servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null)).actividades());
    }

    @Test
    void unaSesionSinUnidadNoDescuentaNada() {
        planActivo();
        sesionManual(1, null, 120);

        assertThat(minutosDeLaReplanificacion()).isEqualTo(300);
    }

    @Test
    void elProgresoYLasSesionesNoSeSumanGanaElMayor() {
        planActivo();
        // progreso 80 % (237,6 min hechos) contra 120 min de sesiones: gana el progreso
        algebra.getUnidades().get(0).setProgreso((short) 80);
        sesionManual(1, 11, 120);
        assertThat(minutosDeLaReplanificacion()).isEqualTo(60); // 297 - 237,6 = 59,4 -> 60

        // progreso 20 % (59,4 min hechos) contra 120 min de sesiones: ganan las sesiones (sumados serian 120)
        algebra.getUnidades().get(0).setProgreso((short) 20);
        assertThat(minutosDeLaReplanificacion()).isEqualTo(180);
    }

    @Test
    void unaSesionDeUnaActividadDeRepasoNoCuentaComoEstudio() {
        planActivo();
        LocalDateTime inicio = LocalDateTime.of(2026, 10, 25, 21, 0);
        ActividadPlanificada repaso = new ActividadPlanificada(1, 11, 101, inicio, inicio.plusMinutes(60), (short) 3, TipoActividad.REPASO, null);
        ReflectionTestUtils.setField(repaso, "id", 77);
        ActividadPlanificada estudio = new ActividadPlanificada(1, 11, 101, inicio, inicio.plusMinutes(60), (short) 3, TipoActividad.ESTUDIO, null);
        ReflectionTestUtils.setField(estudio, "id", 78);
        when(actividadRepository.findAllById(any())).thenReturn(List.of(repaso, estudio));
        // Las dos sesiones no tienen unidad propia: la toman de su actividad.
        sesionDeActividad(77, 60);
        assertThat(minutosDeLaReplanificacion()).isEqualTo(300);

        sesionDeActividad(78, 60);
        assertThat(minutosDeLaReplanificacion()).isEqualTo(240); // solo cuenta la de estudio
    }

    private void sesionDeActividad(int actividadId, int minutos) {
        SesionEstudio sesion = SesionEstudio.iniciar(1, actividadId, ModoSesion.ESTUDIO, null, LocalDateTime.of(2026, 10, 25, 21, 0));
        sesion.cerrar(EstadoSesion.FINALIZADA, LocalDateTime.of(2026, 10, 25, 21, 0).plusMinutes(minutos), minutos);
        sesiones.add(sesion);
    }

    @Test
    void despuesDeConfirmarUnPlanNuevoLoEstudiadoSigueDescontandose() {
        planActivoDelMotor(); // un plan anterior cualquiera
        sesionManual(1, 11, 120);

        servicio.confirmar(USUARIO, pedido("POR_EXAMEN"));
        ArgumentCaptor<PlanEstudio> guardado = ArgumentCaptor.forClass(PlanEstudio.class);
        verify(planRepository).save(guardado.capture());
        PlanEstudio nuevo = guardado.getValue();
        ReflectionTestUtils.setField(nuevo, "id", 8);
        when(planRepository.findByUsuarioIdAndEstado(USUARIO, EstadoPlan.ACTIVO)).thenReturn(Optional.of(nuevo));

        assertThat(minutosDeLaReplanificacion()).isEqualTo(180); // el plan nuevo no tiene actividades cumplidas, igual descuenta
    }

    @Test
    void generarYConfirmarTambienDescuentanLoEstudiado() {
        sesionManual(1, 11, 120);

        assertThat(minutos(servicio.generar(USUARIO, pedido("POR_EXAMEN")).actividades())).isEqualTo(180);
        assertThat(minutos(servicio.confirmar(USUARIO, pedido("POR_EXAMEN")).actividades())).isEqualTo(180);
    }

    @Test
    void unaSesionInterrumpidaCuentaConSuTiempoYUnaSinTiempoNo() {
        planActivo();
        SesionEstudio interrumpida = SesionEstudio.iniciar(1, null, 11, ModoSesion.ESTUDIO, null, LocalDateTime.of(2026, 10, 25, 14, 0));
        interrumpida.cerrar(EstadoSesion.INTERRUMPIDA, LocalDateTime.of(2026, 10, 25, 16, 0), 120);
        sesiones.add(interrumpida);
        SesionEstudio sinTiempo = SesionEstudio.iniciar(1, null, 11, ModoSesion.ESTUDIO, null, LocalDateTime.of(2026, 10, 25, 17, 0));
        ReflectionTestUtils.setField(sinTiempo, "estado", EstadoSesion.INTERRUMPIDA); // sin duracion_minutos
        sesiones.add(sinTiempo);

        assertThat(minutosDeLaReplanificacion()).isEqualTo(180);
    }

    @Test
    void cadaSesionCuentaComoMaximo240MinutosParaElPlan() {
        planActivo();
        sesionManual(1, 11, 600); // cronometro olvidado: cuenta 240

        assertThat(minutosDeLaReplanificacion()).isEqualTo(60); // 297 - 240 = 57 -> 60
    }

    // ---- Ventana de congelamiento (Fase A, R6) -------------------------------

    // Actividad pendiente de 10:00 a 12:00 de hoy (Buenos Aires): "ahora" es 09:00, asi que empieza
    // dentro de las proximas 2 horas y esta congelada.
    private ActividadPlanificada actividadCongelada() {
        LocalDateTime inicioUtc = LocalDateTime.of(2026, 10, 26, 13, 0);
        ActividadPlanificada actividad = new ActividadPlanificada(1, 11, 101, inicioUtc, inicioUtc.plusMinutes(120), (short) 3);
        ReflectionTestUtils.setField(actividad, "id", 50);
        return actividad;
    }

    @Test
    void laActividadCongeladaNoSeMueveYSusMinutosSeDescuentan() {
        planActivo(actividadCongelada());

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(replan.sinCambios()).isEqualTo(1); // la congelada cuenta como sin cambios
        assertThat(replan.eliminadas()).isEmpty();
        assertThat(minutos(replan.agregadas())).isEqualTo(180); // 300 - 120 que ya estan fijos
        assertThat(minutos(replan.actividades())).isEqualTo(300);
        assertThat(replan.actividades()).anyMatch(a -> a.fechaInicio().equals(LocalDateTime.of(2026, 10, 26, 10, 0)));
    }

    @Test
    void actualizarNoReprogramaLaActividadCongelada() {
        ActividadPlanificada congelada = actividadCongelada();
        PlanEstudio plan = planActivo(congelada);

        servicio.actualizar(USUARIO, 7);

        assertThat(congelada.getEstado()).isEqualTo(EstadoActividad.PENDIENTE);
        assertThat(plan.getActividades().stream().filter(a -> a.getEstado() == EstadoActividad.REPROGRAMADA)).isEmpty();
    }

    @Test
    void laVentanaDeCongelamientoNoAplicaAGenerar() {
        planActivo(actividadCongelada()); // hay un plan activo con una actividad "congelable"

        PropuestaPlanResponse propuesta = servicio.generar(USUARIO, pedido("POR_EXAMEN"));

        // Generar ignora el plan activo: planifica todo desde ahora, sin sesiones fijas.
        assertThat(minutos(propuesta.actividades())).isEqualTo(300);
        assertThat(propuesta.actividades().get(0).fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 18, 0));
    }

    @Test
    void replanificarDosVecesSinCambiosNoCreaNiReprogramaNada() {
        PlanEstudio plan = planActivoDelMotor();
        int cantidad = plan.getActividades().size();

        ReplanificacionResponse primera = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));
        assertThat(primera.agregadas()).isEmpty();
        assertThat(primera.eliminadas()).isEmpty();
        assertThat(primera.sinCambios()).isEqualTo(cantidad);

        servicio.actualizar(USUARIO, 7);
        servicio.actualizar(USUARIO, 7);

        assertThat(plan.getActividades()).hasSize(cantidad);
        assertThat(plan.getActividades()).allMatch(a -> a.getEstado() == EstadoActividad.PENDIENTE);
    }

    // ---- Repasos de unidades ya estudiadas (Fase A, R1) -----------------------

    private static final LocalDate FIN_APRENDIZAJE = LocalDate.of(2026, 11, 15);

    // La unidad 11 se estudio por completo (360 min reales) y por ultima vez el 21/10, hace 5 dias.
    private void unidad11EstudiadaElDia21() {
        LocalDateTime fin = LocalDateTime.of(2026, 10, 21, 22, 0); // UTC
        sesiones.add(SesionEstudio.manual(1, 11, fin.minusMinutes(240), fin, 240, null, null, (short) 3));
        sesiones.add(SesionEstudio.manual(1, 11, fin.minusMinutes(480), fin.minusMinutes(360), 120, null, null, (short) 3));
    }

    private List<ActividadResponse> repasosDeLaUnidad11(List<ActividadResponse> actividades) {
        return actividades.stream().filter(a -> a.tipo().equals("REPASO") && Integer.valueOf(11).equals(a.unidadId())).toList();
    }

    private PlanRequest aprendizaje() {
        return new PlanRequest("APRENDIZAJE", null, null, FIN_APRENDIZAJE, null, null, null);
    }

    @Test
    void alGenerarUnPlanPorAprendizajeUnaUnidadEstudiadaTieneSusRepasos() {
        unidad11EstudiadaElDia21();

        List<ActividadResponse> repasos = repasosDeLaUnidad11(servicio.generar(USUARIO, aprendizaje()).actividades());

        // el primero (24/10) ya estaba atrasado: se agenda hoy; el segundo es cerca del 31/10
        assertThat(repasos).hasSize(2);
        assertThat(repasos.get(0).fechaInicio().toLocalDate()).isEqualTo(LocalDate.of(2026, 10, 26));
    }

    @Test
    void unRepasoYaCumplidoEnCualquierPlanNoSeRepite() {
        unidad11EstudiadaElDia21();
        ActividadPlanificada repasoHecho = new ActividadPlanificada(1, 11, null, LocalDateTime.of(2026, 10, 24, 21, 0),
            LocalDateTime.of(2026, 10, 24, 21, 30), (short) 3, TipoActividad.REPASO, null);
        repasoHecho.setEstado(EstadoActividad.CUMPLIDA);
        when(actividadRepository.findByPlanUsuarioIdAndEstado(USUARIO, EstadoActividad.CUMPLIDA)).thenReturn(List.of(repasoHecho));

        assertThat(repasosDeLaUnidad11(servicio.generar(USUARIO, aprendizaje()).actividades())).hasSize(1);
    }

    @Test
    void laFechaDelUltimoEstudioTambienSaleDeUnaActividadDeEstudioCumplida() {
        // sin sesiones: solo una actividad de estudio cumplida el 21/10 que cubre la unidad (reales por progreso)
        algebra.getUnidades().get(0).setProgreso((short) 100);
        ActividadPlanificada estudioHecho = new ActividadPlanificada(1, 11, null, LocalDateTime.of(2026, 10, 21, 20, 0),
            LocalDateTime.of(2026, 10, 21, 22, 0), (short) 3, TipoActividad.ESTUDIO, null);
        estudioHecho.setEstado(EstadoActividad.CUMPLIDA);
        when(actividadRepository.findByPlanUsuarioIdAndEstado(USUARIO, EstadoActividad.CUMPLIDA)).thenReturn(List.of(estudioHecho));

        assertThat(repasosDeLaUnidad11(servicio.generar(USUARIO, aprendizaje()).actividades())).hasSize(2);
    }

    @Test
    void unaUnidadConProgreso100PeroSinEstudioRealNoGeneraRepasos() {
        algebra.getUnidades().get(0).setProgreso((short) 100);

        // sin repasos ni estudio pendiente no queda nada para planificar (el error de siempre)
        assertThatThrownBy(() -> servicio.generar(USUARIO, aprendizaje())).isInstanceOf(InformacionInsuficienteException.class);
    }

    @Test
    void alReplanificarUnaUnidadEstudiadaConservaSusRepasosSinReprogramarlos() {
        unidad11EstudiadaElDia21();
        confirmarYDejarActivo(aprendizaje());

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));

        assertThat(repasosDeLaUnidad11(replan.actividades())).hasSize(2);   // no se pierden (antes quedaban en 0)
        assertThat(replan.agregadas()).isEmpty();                            // y no se reprograman sin motivo
        assertThat(replan.eliminadas()).isEmpty();
    }

    // ---- SESION_NO_CUMPLIDA no se revierte sola (Fase A, R5) -------------------

    @Test
    void laSesionNoCumplidaQuedaGuardadaAunqueElRecalculoFalle() {
        PlanEstudio plan = planActivoDelMotor();
        bloques.clear(); // sin disponibilidad el recalculo lanza InformacionInsuficienteException
        TransactionStatus marca = org.mockito.Mockito.mock(TransactionStatus.class);
        TransactionStatus recalculo = org.mockito.Mockito.mock(TransactionStatus.class);
        when(gestorTransacciones.getTransaction(any())).thenReturn(marca, recalculo);

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("SESION_NO_CUMPLIDA", 1)))
            .isInstanceOf(InformacionInsuficienteException.class)
            .hasMessageContaining("disponibilidad");

        // la actividad quedo NO_CUMPLIDA...
        assertThat(plan.getActividades().get(0).getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        // ...porque la marca se confirmo en su propia transaccion, ANTES del recalculo, y solo este se revirtio
        InOrder orden = org.mockito.Mockito.inOrder(gestorTransacciones);
        orden.verify(gestorTransacciones).commit(marca);
        orden.verify(gestorTransacciones).rollback(recalculo);
        verify(gestorTransacciones, never()).rollback(marca);
    }

    @Test
    void siLaMarcaFallaNoSeIntentaRecalcular() {
        planActivoDelMotor();
        org.mockito.Mockito.clearInvocations(materiaRepository); // generar ya las uso para armar el plan

        assertThatThrownBy(() -> servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("SESION_NO_CUMPLIDA", 999)))
            .isInstanceOf(ActividadNoEncontradaException.class);

        verify(materiaRepository, never()).findByUsuarioIdAndArchivada(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    // ---- Evaluacion objetivo vencida en un plan personalizado (Fase A, R10) ----

    private Evaluacion parcialDeFisica() {
        return fisica.getEvaluaciones().stream().filter(e -> e.getId() == 102).findFirst().get();
    }

    // Plan personalizado por examen de Fisica contra el parcial 102 (2/11), ya confirmado y activo.
    private PlanEstudio planPersonalizadoContraElParcial() {
        agregarFisica();
        agregarFinalYVencidaEnFisica();
        return confirmarYDejarActivo(examenDeFisica(102));
    }

    @Test
    void siLaEvaluacionObjetivoYaTieneNotaSePasaALaSiguienteYSeAvisa() {
        PlanEstudio plan = planPersonalizadoContraElParcial();
        parcialDeFisica().setNota(new BigDecimal("7"));

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_EVALUACION", null));

        assertThat(replan.actividades()).isNotEmpty();
        assertThat(replan.actividades()).allMatch(a -> Integer.valueOf(103).equals(a.evaluacionId()));
        assertThat(replan.avisos()).contains("Se cambió la evaluación objetivo de Fisica de Parcial Fisica a Final Fisica");
        // proponer solo muestra el aviso: el plan guardado sigue igual
        assertThat(plan.getUnidades()).allMatch(u -> Integer.valueOf(102).equals(u.getEvaluacionId()));
    }

    @Test
    void siLaEvaluacionObjetivoYaPasoSePasaALaSiguienteYActualizarGuardaElCambio() {
        PlanEstudio plan = planPersonalizadoContraElParcial();
        parcialDeFisica().setFecha(LocalDate.of(2026, 10, 20)); // ya no es futura

        PlanResponse actualizado = servicio.actualizar(USUARIO, 7);

        // las dos unidades del plan quedan apuntando a la evaluacion nueva
        assertThat(plan.getUnidades()).hasSize(2);
        assertThat(plan.getUnidades()).allMatch(u -> Integer.valueOf(103).equals(u.getEvaluacionId()));
        assertThat(actualizado.actividades().stream().filter(a -> a.estado().equals("PENDIENTE")))
            .isNotEmpty().allMatch(a -> Integer.valueOf(103).equals(a.evaluacionId()));
    }

    @Test
    void sinOtraEvaluacionFuturaLaMateriaQuedaAfueraConElAvisoDeSiempre() {
        agregarFisica();
        PlanEstudio plan = confirmarYDejarActivo(examenDeFisica(102));
        parcialDeFisica().setNota(new BigDecimal("7"));

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_EVALUACION", null));

        assertThat(replan.actividades()).isEmpty();
        assertThat(replan.avisos()).anyMatch(a -> a.contains("no tiene una evaluación futura"));
        assertThat(replan.avisos()).noneMatch(a -> a.startsWith("Se cambió la evaluación objetivo"));
        assertThat(plan.getUnidades()).allMatch(u -> Integer.valueOf(102).equals(u.getEvaluacionId()));
    }

    @Test
    void unaEvaluacionObjetivoVigenteNoSeToca() {
        PlanEstudio plan = planPersonalizadoContraElParcial();

        ReplanificacionResponse replan = servicio.proponerReplanificacion(USUARIO, new EventoPlanRequest("CAMBIO_EVALUACION", null));

        assertThat(replan.avisos()).noneMatch(a -> a.startsWith("Se cambió la evaluación objetivo"));
        assertThat(replan.actividades()).allMatch(a -> Integer.valueOf(102).equals(a.evaluacionId()));
        assertThat(plan.getUnidades()).allMatch(u -> Integer.valueOf(102).equals(u.getEvaluacionId()));
    }

    @Test
    void laRespuestaDelPlanExponeLasHorasDeCongelamiento() {
        planActivoDelMotor();

        assertThat(servicio.obtenerActivo(USUARIO).congelamientoHoras()).isEqualTo(ConfiguracionMotor.porDefecto().congelamientoHoras());
    }

    // ---- Historial de replanificaciones y fecha de estado (Fase B, paso 1) ------

    private void registroConId(int id) {
        org.mockito.Mockito.doAnswer(invocacion -> {
            RegistroReplanificacion guardado = invocacion.getArgument(0);
            ReflectionTestUtils.setField(guardado, "id", id);
            return guardado;
        }).when(registroRepository).save(any(RegistroReplanificacion.class));
    }

    @Test
    void actualizarConCambiosGuardaElHistorialYVinculaLasActividadesNuevas() {
        PlanEstudio plan = planActivoDelMotor();
        bloquearElMartes27();
        registroConId(5);

        servicio.actualizar(USUARIO, 7);

        ArgumentCaptor<RegistroReplanificacion> guardado = ArgumentCaptor.forClass(RegistroReplanificacion.class);
        verify(registroRepository).save(guardado.capture());
        RegistroReplanificacion registro = guardado.getValue();
        assertThat(registro.getOrigen()).isEqualTo(OrigenReplanificacion.MANUAL);
        assertThat(registro.getMotivo()).isEqualTo(MotivoReplanificacion.SOLICITUD_USUARIO);
        assertThat(registro.getCantAgregadas()).isPositive();
        assertThat(registro.getCantQuitadas()).isPositive();
        long vinculadas = plan.getActividades().stream().filter(a -> Integer.valueOf(5).equals(a.getReplanificacionId())).count();
        assertThat(vinculadas).isEqualTo(registro.getCantAgregadas());
        // lo reprogramado guarda cuando cambio de estado (ahora, en UTC)
        assertThat(plan.getActividades().stream().filter(a -> a.getEstado() == EstadoActividad.REPROGRAMADA))
            .isNotEmpty().allMatch(a -> LocalDateTime.of(2026, 10, 26, 12, 0).equals(a.getFechaEstado()));
    }

    @Test
    void actualizarGuardaElOrigenYElMotivoPedidos() {
        planActivoDelMotor();
        bloquearElMartes27();
        registroConId(6);

        servicio.actualizar(USUARIO, 7, OrigenReplanificacion.ASISTENTE, MotivoReplanificacion.CAMBIO_DISPONIBILIDAD);

        ArgumentCaptor<RegistroReplanificacion> guardado = ArgumentCaptor.forClass(RegistroReplanificacion.class);
        verify(registroRepository).save(guardado.capture());
        assertThat(guardado.getValue().getOrigen()).isEqualTo(OrigenReplanificacion.ASISTENTE);
        assertThat(guardado.getValue().getMotivo()).isEqualTo(MotivoReplanificacion.CAMBIO_DISPONIBILIDAD);
    }

    @Test
    void siElPlanQuedaIgualNoSeGuardaHistorial() {
        planActivoDelMotor();

        servicio.actualizar(USUARIO, 7);

        verify(registroRepository, never()).save(any());
    }

    @Test
    void laActividadVencidaQuedaNoCumplidaConSuFechaDeEstado() {
        ActividadPlanificada vencida = new ActividadPlanificada(1, 11, 101, LocalDateTime.of(2026, 10, 25, 20, 0),
            LocalDateTime.of(2026, 10, 25, 21, 0), (short) 3);
        planActivo(vencida);

        servicio.actualizar(USUARIO, 7);

        assertThat(vencida.getEstado()).isEqualTo(EstadoActividad.NO_CUMPLIDA);
        assertThat(vencida.getFechaEstado()).isEqualTo(LocalDateTime.of(2026, 10, 26, 12, 0));
    }

    @Test
    void elMotivoSeValidaContraLosValoresPermitidos() {
        assertThat(MotivoReplanificacion.de(null)).isEqualTo(MotivoReplanificacion.SOLICITUD_USUARIO);
        assertThat(MotivoReplanificacion.de("CAMBIO_EVALUACION")).isEqualTo(MotivoReplanificacion.CAMBIO_EVALUACION);
        assertThatThrownBy(() -> MotivoReplanificacion.de("OTRO")).isInstanceOf(SolicitudPlanInvalidaException.class)
            .hasMessageContaining("SOLICITUD_USUARIO");
    }

    @Test
    void elHistorialSoloLoVeElDuenoDelPlan() {
        PlanEstudio plan = planActivo();
        when(planRepository.findByIdAndUsuarioId(7, USUARIO)).thenReturn(Optional.of(plan));
        RegistroReplanificacion registro = new RegistroReplanificacion(plan, LocalDateTime.of(2026, 10, 26, 12, 0),
            OrigenReplanificacion.MANUAL, MotivoReplanificacion.SOLICITUD_USUARIO, null, 3, 2, 10, false);
        when(registroRepository.findByPlanIdOrderByFechaDesc(7)).thenReturn(List.of(registro));

        assertThat(servicio.listarReplanificaciones(USUARIO, 7)).hasSize(1);
        assertThat(servicio.listarReplanificaciones(USUARIO, 7).get(0).agregadas()).isEqualTo(3);
        assertThatThrownBy(() -> servicio.listarReplanificaciones(99, 7)).isInstanceOf(PlanNoEncontradoException.class);
    }

    // ---- Eliminar el plan (Fase B, paso 2) -------------------------------------

    @Test
    void eliminarPasaElPlanADescartadoYConservaSusActividadesYSesiones() {
        ActividadPlanificada cumplida = actividadCongelada();
        cumplida.setEstado(EstadoActividad.CUMPLIDA);
        ActividadPlanificada pendiente = new ActividadPlanificada(1, 11, 101, LocalDateTime.of(2026, 10, 28, 21, 0),
            LocalDateTime.of(2026, 10, 28, 22, 0), (short) 3);
        PlanEstudio plan = planActivo(cumplida, pendiente);

        servicio.eliminar(USUARIO, 7);

        assertThat(plan.getEstado()).isEqualTo(EstadoPlan.DESCARTADO);
        assertThat(plan.getFechaCierre()).isEqualTo(LocalDateTime.of(2026, 10, 26, 12, 0));
        // borrado logico: nada se borra y las actividades siguen como estaban
        assertThat(plan.getActividades()).containsExactly(cumplida, pendiente);
        assertThat(cumplida.getEstado()).isEqualTo(EstadoActividad.CUMPLIDA);
        verify(planRepository, never()).delete(any());
        verify(planRepository, never()).deleteById(any());
        verify(actividadRepository, never()).delete(any());
        verify(actividadRepository, never()).deleteAll(any());
        verify(sesionRepository, never()).delete(any());
    }

    @Test
    void noSePuedeEliminarUnPlanDeOtroUsuario() {
        planActivo();

        assertThatThrownBy(() -> servicio.eliminar(99, 7)).isInstanceOf(PlanNoEncontradoException.class);
    }

    @Test
    void noSePuedeEliminarUnPlanQueNoEstaActivo() {
        PlanEstudio plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN,
            LocalDateTime.of(2026, 10, 1, 12, 0), LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 10));
        plan.setEstado(EstadoPlan.REEMPLAZADO);
        when(planRepository.findByIdAndUsuarioId(8, USUARIO)).thenReturn(Optional.of(plan));

        assertThatThrownBy(() -> servicio.eliminar(USUARIO, 8)).isInstanceOf(SolicitudPlanInvalidaException.class)
            .hasMessageContaining("REEMPLAZADO");
    }

    // ---- Replanificacion automatica (Fase B, paso 3.3) --------------------------

    @Test
    void laReplanificacionAutomaticaConCambiosAplicaYGuardaElHistorialAutomaticoPorDesvio() {
        PlanEstudio plan = planActivoDelMotor();
        bloquearElMartes27();
        registroConId(9);

        PlanService.ResultadoAutomatico resultado = servicio.replanificarAutomaticamente(USUARIO, 7, "no se cumplieron 2 de 3");

        assertThat(resultado.tipo()).isEqualTo(PlanService.ResultadoAutomatico.Tipo.APLICADA);
        ArgumentCaptor<RegistroReplanificacion> guardado = ArgumentCaptor.forClass(RegistroReplanificacion.class);
        verify(registroRepository).save(guardado.capture());
        assertThat(guardado.getValue().getOrigen()).isEqualTo(OrigenReplanificacion.AUTOMATICA);
        assertThat(guardado.getValue().getMotivo()).isEqualTo(MotivoReplanificacion.DESVIO);
        assertThat(guardado.getValue().getDetalle()).isEqualTo("no se cumplieron 2 de 3");
        assertThat(resultado.agregadas()).isEqualTo(guardado.getValue().getCantAgregadas()).isPositive();
        // las nuevas llevan el id de la replanificacion y lo reprogramado guarda cuando cambio de estado
        assertThat(plan.getActividades().stream().filter(a -> Integer.valueOf(9).equals(a.getReplanificacionId())).count())
            .isEqualTo(resultado.agregadas());
        assertThat(plan.getActividades().stream().filter(a -> a.getEstado() == EstadoActividad.REPROGRAMADA))
            .isNotEmpty().allMatch(a -> a.getFechaEstado() != null);
    }

    @Test
    void laReplanificacionAutomaticaSinCambiosNoGuardaNada() {
        PlanEstudio plan = planActivoDelMotor();
        int actividades = plan.getActividades().size();

        PlanService.ResultadoAutomatico resultado = servicio.replanificarAutomaticamente(USUARIO, 7, "x");

        assertThat(resultado.tipo()).isEqualTo(PlanService.ResultadoAutomatico.Tipo.SIN_CAMBIOS);
        assertThat(plan.getActividades()).hasSize(actividades);
        verify(registroRepository, never()).save(any());
    }

    @Test
    void laReplanificacionAutomaticaConSobrecargaNoAplicaNada() {
        PlanEstudio plan = planActivoDelMotor();
        int actividades = plan.getActividades().size();
        for (int dia = 27; dia <= 31; dia++) {
            bloques.add(BloqueDisponibilidad.excepcion(USUARIO, LocalDate.of(2026, 10, dia), LocalTime.of(0, 0), LocalTime.of(23, 59), false));
        }

        PlanService.ResultadoAutomatico resultado = servicio.replanificarAutomaticamente(USUARIO, 7, "x");

        assertThat(resultado.tipo()).isEqualTo(PlanService.ResultadoAutomatico.Tipo.SOBRECARGA);
        assertThat(resultado.faltanteMinutos()).isEqualTo(60);
        assertThat(plan.getActividades()).hasSize(actividades);
        assertThat(plan.getActividades()).allMatch(a -> a.getEstado() == EstadoActividad.PENDIENTE);
        verify(registroRepository, never()).save(any());
    }

    // ---- La version del plan sube aunque solo cambien las actividades (Fase B, R4) ----

    @Test
    void alAplicarCambiosSeForzaElIncrementoDeLaVersionDelPlan() {
        PlanEstudio plan = planActivoDelMotor();
        bloquearElMartes27();

        servicio.actualizar(USUARIO, 7);

        verify(entityManager).lock(plan, jakarta.persistence.LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    }

    @Test
    void laReplanificacionAutomaticaConCambiosTambienForzaLaVersion() {
        PlanEstudio plan = planActivoDelMotor();
        bloquearElMartes27();

        servicio.replanificarAutomaticamente(USUARIO, 7, "x");

        verify(entityManager).lock(plan, jakarta.persistence.LockModeType.OPTIMISTIC_FORCE_INCREMENT);
    }

    @Test
    void laReplanificacionAutomaticaSinCambiosNoTocaLaVersion() {
        planActivoDelMotor();

        servicio.replanificarAutomaticamente(USUARIO, 7, "x");

        verify(entityManager, never()).lock(any(), any());
    }

    // ---- Viabilidad del plan vigente (Fase C): solo lectura ----

    @Test
    void laViabilidadDelPlanActivoSeCalculaSinModificarNada() {
        PlanEstudio plan = planActivoDelMotor();
        when(planRepository.findByIdAndUsuarioId(7, USUARIO)).thenReturn(Optional.of(plan));
        List<EstadoActividad> estadosAntes = plan.getActividades().stream().map(ActividadPlanificada::getEstado).toList();
        int actividadesAntes = plan.getActividades().size();

        var informe = servicio.viabilidad(USUARIO, 7);

        assertThat(informe).isNotEmpty();
        assertThat(informe.get(0).materiaNombre()).isEqualTo("Algebra");
        // ni el plan, ni sus actividades, ni el historial, ni la version se tocan
        assertThat(plan.getActividades()).hasSize(actividadesAntes);
        assertThat(plan.getActividades().stream().map(ActividadPlanificada::getEstado).toList()).isEqualTo(estadosAntes);
        verify(planRepository, never()).save(any());
        verify(actividadRepository, never()).save(any());
        verify(actividadRepository, never()).saveAll(any());
        verify(registroRepository, never()).save(any());
        verifyNoInteractions(entityManager);
    }

    @Test
    void laViabilidadDeUnPlanQueNoEstaActivoEsNull() {
        PlanEstudio plan = planActivo();
        plan.cerrar(EstadoPlan.FINALIZADO, LocalDateTime.of(2026, 10, 26, 3, 0));
        when(planRepository.findByIdAndUsuarioId(7, USUARIO)).thenReturn(Optional.of(plan));

        assertThat(servicio.viabilidad(USUARIO, 7)).isNull();
    }

    @Test
    void laViabilidadDeUnPlanAjenoDa404() {
        assertThatThrownBy(() -> servicio.viabilidad(99, 7)).isInstanceOf(PlanNoEncontradoException.class);
    }

    @Test
    void sinInformacionSuficienteLaViabilidadVieneVacia() {
        PlanEstudio plan = planActivoDelMotor();
        when(planRepository.findByIdAndUsuarioId(7, USUARIO)).thenReturn(Optional.of(plan));
        bloques.clear(); // el estudiante borro toda su disponibilidad

        assertThat(servicio.viabilidad(USUARIO, 7)).isEmpty();
    }

    // ---- Marca "Nueva" en el calendario (Fase C): la actividad dice de que replanificacion nacio ----

    @Test
    void laRespuestaDelPlanTraeElIdDeLaReplanificacionDeLasActividadesNuevas() {
        ActividadPlanificada nueva = actividadCongelada();
        nueva.setReplanificacionId(42);
        ActividadPlanificada comun = new ActividadPlanificada(1, 11, 101, LocalDateTime.of(2026, 10, 28, 21, 0),
            LocalDateTime.of(2026, 10, 28, 22, 0), (short) 3);
        ReflectionTestUtils.setField(comun, "id", 51);
        planActivo(nueva, comun);

        var actividades = servicio.obtenerActivo(USUARIO).actividades();

        assertThat(actividades.get(0).replanificacionId()).isEqualTo(42);
        assertThat(actividades.get(1).replanificacionId()).isNull();
    }

    @Test
    void laPropuestaNoTraeReplanificacionId() {
        assertThat(servicio.generar(USUARIO, pedido("POR_EXAMEN")).actividades())
            .allMatch(a -> a.replanificacionId() == null);
    }
}
