package com.saap.estudio.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.estudio.dto.FinalizarSesionRequest;
import com.saap.estudio.dto.IniciarSesionRequest;
import com.saap.estudio.dto.ManualSesionRequest;
import com.saap.estudio.dto.SesionResponse;
import com.saap.estudio.dto.ValorarSesionRequest;
import com.saap.estudio.excepcion.SesionEnCursoException;
import com.saap.estudio.excepcion.SesionNoEncontradaException;
import com.saap.estudio.excepcion.SesionNoModificableException;
import com.saap.estudio.excepcion.SolicitudEstudioInvalidaException;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.ModoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.planificacion.excepcion.ActividadNoEncontradaException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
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

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests de CU-07 a nivel servicio, con repositorios simulados.
// "Ahora" es lunes 26/10/2026 a las 09:00 de Buenos Aires (12:00 UTC).
// El usuario 1 tiene la materia 1 ("Algebra"); el usuario 2 no tiene nada.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SesionServiceTest {

    private static final Integer USUARIO = 1;
    private static final LocalDateTime AHORA_UTC = LocalDateTime.of(2026, 10, 26, 12, 0);

    @Mock
    private SesionEstudioRepository sesionRepository;
    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private ActividadPlanificadaRepository actividadRepository;

    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);
    private SesionService servicio;
    private Materia algebra;

    @BeforeEach
    void preparar() {
        servicio = new SesionService(sesionRepository, materiaRepository, actividadRepository, reloj);

        algebra = new Materia(USUARIO, "Algebra", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(algebra, "id", 1);
        when(materiaRepository.findByUsuarioId(USUARIO)).thenReturn(List.of(algebra));
        when(materiaRepository.findByIdAndUsuarioId(1, USUARIO)).thenReturn(Optional.of(algebra));

        when(sesionRepository.save(any(SesionEstudio.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ---- helpers ----------------------------------------------------------

    private IniciarSesionRequest iniciarRequest(String modo, Integer materiaId, Integer actividadId, String objetivo) {
        return new IniciarSesionRequest(modo, materiaId, actividadId, objetivo);
    }

    private FinalizarSesionRequest finalizarRequest(boolean interrumpida) {
        return new FinalizarSesionRequest(interrumpida, null, null);
    }

    // Sesion en curso que empezo hace "minutos" minutos, guardada con el id 10.
    private SesionEstudio sesionEnCurso(ModoSesion modo, Integer actividadId, String objetivo, int minutos) {
        SesionEstudio sesion = SesionEstudio.iniciar(1, actividadId, modo, objetivo, AHORA_UTC.minusMinutes(minutos));
        ReflectionTestUtils.setField(sesion, "id", 10);
        when(sesionRepository.findById(10)).thenReturn(Optional.of(sesion));
        return sesion;
    }

    // Actividad pendiente (id 5) de la materia 1 en un plan activo del usuario.
    private ActividadPlanificada actividadPendiente() {
        PlanEstudio plan = new PlanEstudio(USUARIO, TipoPlan.POR_EXAMEN, AHORA_UTC, LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 28));
        ActividadPlanificada actividad = new ActividadPlanificada(1, 11, 101, AHORA_UTC.plusHours(9), AHORA_UTC.plusHours(11), (short) 3);
        ReflectionTestUtils.setField(actividad, "id", 5);
        plan.agregarActividad(actividad);
        when(actividadRepository.findByIdAndPlanUsuarioId(5, USUARIO)).thenReturn(Optional.of(actividad));
        return actividad;
    }

    // ---- iniciar ----------------------------------------------------------

    @Test
    void iniciarCreaUnaSesionEnCursoConLaHoraActual() {
        SesionResponse sesion = servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", 1, null, "Resolver la practica 3"));

        ArgumentCaptor<SesionEstudio> guardada = ArgumentCaptor.forClass(SesionEstudio.class);
        org.mockito.Mockito.verify(sesionRepository).save(guardada.capture());
        assertThat(guardada.getValue().getEstado()).isEqualTo(EstadoSesion.EN_CURSO);
        assertThat(guardada.getValue().getFechaInicio()).isEqualTo(AHORA_UTC);
        assertThat(sesion.materiaNombre()).isEqualTo("Algebra");
        assertThat(sesion.objetivo()).isEqualTo("Resolver la practica 3");
        assertThat(sesion.segundosTranscurridos()).isZero();
        assertThat(sesion.fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 9, 0)); // en hora local
    }

    @Test
    void iniciarDesdeUnaActividadTomaLaMateriaDeLaActividad() {
        actividadPendiente();

        SesionResponse sesion = servicio.iniciar(USUARIO, iniciarRequest("POMODORO", null, 5, null));

        assertThat(sesion.materiaId()).isEqualTo(1);
        assertThat(sesion.actividadId()).isEqualTo(5);
        assertThat(sesion.modo()).isEqualTo("POMODORO");
    }

    @Test
    void iniciarConUnObjetivoEnBlancoNoGuardaObjetivo() {
        SesionResponse sesion = servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", 1, null, "   "));

        assertThat(sesion.objetivo()).isNull();
    }

    @Test
    void noSePuedeIniciarConUnaMateriaDeOtroUsuario() {
        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", 99, null, null)))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void noSePuedeIniciarConUnaActividadDeOtroUsuario() {
        when(actividadRepository.findByIdAndPlanUsuarioId(5, 2)).thenReturn(Optional.empty());
        when(materiaRepository.findByUsuarioId(2)).thenReturn(List.of());

        assertThatThrownBy(() -> servicio.iniciar(2, iniciarRequest("ESTUDIO", null, 5, null)))
            .isInstanceOf(ActividadNoEncontradaException.class);
    }

    @Test
    void noSePuedeIniciarDesdeUnaActividadQueYaNoEstaPendiente() {
        actividadPendiente().setEstado(EstadoActividad.REPROGRAMADA);

        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", null, 5, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("pendiente");
    }

    @Test
    void laMateriaTieneQueCoincidirConLaDeLaActividad() {
        actividadPendiente();

        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", 2, 5, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("no coincide");
    }

    @Test
    void hayQueIndicarMateriaOActividad() {
        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", null, null, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class);
    }

    @Test
    void elModoDebeSerEstudioOPomodoro() {
        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("OTRO", 1, null, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class);
        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("MANUAL", 1, null, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class);
    }

    @Test
    void soloPuedeHaberUnaSesionEnCursoALaVez() {
        SesionEstudio abierta = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 5);
        when(sesionRepository.findFirstByMateriaIdInAndEstado(any(), eq(EstadoSesion.EN_CURSO))).thenReturn(Optional.of(abierta));

        assertThatThrownBy(() -> servicio.iniciar(USUARIO, iniciarRequest("ESTUDIO", 1, null, null)))
            .isInstanceOf(SesionEnCursoException.class);
    }

    // ---- finalizar e interrumpir -----------------------------------------

    @Test
    void finalizarCalculaLaDuracionConElReloj() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 45);

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(sesion.getEstado()).isEqualTo(EstadoSesion.FINALIZADA);
        assertThat(sesion.getDuracionMinutos()).isEqualTo(45);
        assertThat(sesion.getFechaFin()).isEqualTo(AHORA_UTC);
        assertThat(respuesta.duracionMinutos()).isEqualTo(45);
        assertThat(respuesta.segundosTranscurridos()).isNull();
    }

    @Test
    void enPomodoroLosDescansosNoCuentanComoEstudio() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.POMODORO, null, null, 60);

        servicio.finalizar(USUARIO, 10, new FinalizarSesionRequest(false, 25, 5));

        assertThat(sesion.getDuracionMinutos()).isEqualTo(50); // 60 - 2 descansos de 5
    }

    @Test
    void unPomodoroFinalizadoMuchoDespuesSoloCuentaElPomodoroCompleto() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.POMODORO, null, null, 300); // el estudiante se olvido de finalizar

        servicio.finalizar(USUARIO, 10, new FinalizarSesionRequest(false, 25, 5));

        assertThat(sesion.getDuracionMinutos()).isEqualTo(100); // 4 bloques de 25
        assertThat(sesion.getFechaFin()).isEqualTo(AHORA_UTC.minusMinutes(300).plusMinutes(115));
    }

    @Test
    void unPomodoroCompletoFinalizadoAlTerminarTiene100MinutosDeEstudio() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.POMODORO, null, null, 115);

        servicio.finalizar(USUARIO, 10, new FinalizarSesionRequest(false, 25, 5));

        assertThat(sesion.getDuracionMinutos()).isEqualTo(100);
    }

    @Test
    void enPomodoroSinConfiguracionSeUsan25Y5() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.POMODORO, null, null, 60);

        servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(sesion.getDuracionMinutos()).isEqualTo(50);
    }

    @Test
    void enModoEstudioLaConfiguracionDePomodoroNoAfectaLaDuracion() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 60);

        servicio.finalizar(USUARIO, 10, new FinalizarSesionRequest(false, 25, 5));

        assertThat(sesion.getDuracionMinutos()).isEqualTo(60);
    }

    @Test
    void interrumpirGuardaElTiempoParcial() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 20);

        servicio.finalizar(USUARIO, 10, finalizarRequest(true));

        assertThat(sesion.getEstado()).isEqualTo(EstadoSesion.INTERRUMPIDA);
        assertThat(sesion.getDuracionMinutos()).isEqualTo(20);
    }

    @Test
    void finalizarUnaSesionDeUnaActividadLaMarcaCumplida() {
        ActividadPlanificada actividad = actividadPendiente();
        sesionEnCurso(ModoSesion.ESTUDIO, 5, null, 60);

        servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(actividad.getEstado()).isEqualTo(EstadoActividad.CUMPLIDA);
    }

    @Test
    void interrumpirUnaSesionDeUnaActividadLaDejaPendiente() {
        ActividadPlanificada actividad = actividadPendiente();
        sesionEnCurso(ModoSesion.ESTUDIO, 5, null, 10);

        servicio.finalizar(USUARIO, 10, finalizarRequest(true));

        assertThat(actividad.getEstado()).isEqualTo(EstadoActividad.PENDIENTE);
    }

    @Test
    void finalizarNoPisaUnaActividadQueYaFueReprogramada() {
        ActividadPlanificada actividad = actividadPendiente();
        sesionEnCurso(ModoSesion.ESTUDIO, 5, null, 30);
        actividad.setEstado(EstadoActividad.REPROGRAMADA); // el plan se replanifico mientras estudiaba

        servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(actividad.getEstado()).isEqualTo(EstadoActividad.REPROGRAMADA);
    }

    @Test
    void noSePuedeFinalizarDosVecesLaMismaSesion() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 10);
        sesion.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC, 10);

        assertThatThrownBy(() -> servicio.finalizar(USUARIO, 10, finalizarRequest(false)))
            .isInstanceOf(SesionNoModificableException.class);
    }

    @Test
    void noSePuedeFinalizarLaSesionDeOtroUsuario() {
        sesionEnCurso(ModoSesion.ESTUDIO, null, null, 10);
        when(materiaRepository.findByIdAndUsuarioId(1, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.finalizar(2, 10, finalizarRequest(false)))
            .isInstanceOf(SesionNoEncontradaException.class);
    }

    @Test
    void unaSesionInexistenteSeInformaComoNoEncontrada() {
        when(sesionRepository.findById(77)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.finalizar(USUARIO, 77, finalizarRequest(false)))
            .isInstanceOf(SesionNoEncontradaException.class);
    }

    // ---- valorar ----------------------------------------------------------

    @Test
    void valorarGuardaLaValoracionYElObjetivoCumplido() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, "Terminar la guia", 30);
        sesion.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC, 30);

        SesionResponse respuesta = servicio.valorar(USUARIO, 10, new ValorarSesionRequest((short) 4, true));

        assertThat(respuesta.valoracion()).isEqualTo((short) 4);
        assertThat(respuesta.objetivoCumplido()).isTrue();
    }

    @Test
    void sinObjetivoNoSeGuardaSiLoCumplio() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC, 30);

        SesionResponse respuesta = servicio.valorar(USUARIO, 10, new ValorarSesionRequest((short) 3, true));

        assertThat(respuesta.valoracion()).isEqualTo((short) 3);
        assertThat(respuesta.objetivoCumplido()).isNull();
    }

    @Test
    void tambienSePuedeValorarUnaSesionInterrumpida() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 5);
        sesion.cerrar(EstadoSesion.INTERRUMPIDA, AHORA_UTC, 5);

        SesionResponse respuesta = servicio.valorar(USUARIO, 10, new ValorarSesionRequest((short) 2, null));

        assertThat(respuesta.valoracion()).isEqualTo((short) 2);
    }

    @Test
    void noSePuedeValorarUnaSesionEnCurso() {
        sesionEnCurso(ModoSesion.ESTUDIO, null, null, 5);

        assertThatThrownBy(() -> servicio.valorar(USUARIO, 10, new ValorarSesionRequest((short) 5, null)))
            .isInstanceOf(SesionNoModificableException.class);
    }

    // ---- registro manual --------------------------------------------------

    @Test
    void elRegistroManualGuardaUnaSesionCerradaYValorada() {
        SesionResponse respuesta = servicio.registrarManual(USUARIO,
            new ManualSesionRequest(1, 90, (short) 4, null, "Clase de apoyo", true));

        assertThat(respuesta.modo()).isEqualTo("MANUAL");
        assertThat(respuesta.estado()).isEqualTo("FINALIZADA");
        assertThat(respuesta.duracionMinutos()).isEqualTo(90);
        assertThat(respuesta.valoracion()).isEqualTo((short) 4);
        assertThat(respuesta.objetivoCumplido()).isTrue();
        // sin fecha de inicio se asume que termino ahora
        assertThat(respuesta.fechaFin()).isEqualTo(LocalDateTime.of(2026, 10, 26, 9, 0));
        assertThat(respuesta.fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 26, 7, 30));
    }

    // Registro manual con una actividad del plan (opcional, igual que al iniciar el cronometro).
    private ManualSesionRequest manualConActividad(Integer materiaId, Integer actividadId) {
        return new ManualSesionRequest(materiaId, 60, (short) 4, null, null, null, null, actividadId);
    }

    @Test
    void elRegistroManualDeUnaActividadTomaSuMateriaYSuUnidadYLaMarcaCumplida() {
        ActividadPlanificada actividad = actividadPendiente();

        SesionResponse respuesta = servicio.registrarManual(USUARIO, manualConActividad(null, 5));

        assertThat(respuesta.materiaId()).isEqualTo(1);
        assertThat(respuesta.actividadId()).isEqualTo(5);
        assertThat(respuesta.modo()).isEqualTo("MANUAL");
        ArgumentCaptor<SesionEstudio> guardada = ArgumentCaptor.forClass(SesionEstudio.class);
        verify(sesionRepository).save(guardada.capture());
        assertThat(guardada.getValue().getUnidadId()).isEqualTo(actividad.getUnidadId());
        assertThat(actividad.getEstado()).isEqualTo(EstadoActividad.CUMPLIDA);
    }

    @Test
    void elRegistroManualSinActividadNoTocaElPlan() {
        ActividadPlanificada actividad = actividadPendiente();

        SesionResponse respuesta = servicio.registrarManual(USUARIO, manualConActividad(1, null));

        assertThat(respuesta.actividadId()).isNull();
        assertThat(actividad.getEstado()).isEqualTo(EstadoActividad.PENDIENTE);
    }

    @Test
    void elRegistroManualNoAceptaUnaActividadDeOtroUsuario() {
        actividadPendiente();

        assertThatThrownBy(() -> servicio.registrarManual(2, manualConActividad(null, 5)))
            .isInstanceOf(ActividadNoEncontradaException.class);
    }

    @Test
    void elRegistroManualNoAceptaUnaActividadQueYaNoEstaPendiente() {
        actividadPendiente().setEstado(EstadoActividad.REPROGRAMADA);

        assertThatThrownBy(() -> servicio.registrarManual(USUARIO, manualConActividad(null, 5)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("pendiente");
    }

    @Test
    void elRegistroManualExigeQueLaMateriaCoincidaConLaDeLaActividad() {
        actividadPendiente();

        assertThatThrownBy(() -> servicio.registrarManual(USUARIO, manualConActividad(2, 5)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("no coincide");
    }

    @Test
    void elRegistroManualExigeMateriaOActividad() {
        assertThatThrownBy(() -> servicio.registrarManual(USUARIO, manualConActividad(null, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("materia o la actividad");
    }

    @Test
    void elRegistroManualAdmiteUnaFechaDeInicioPasadaEnHoraLocal() {
        SesionResponse respuesta = servicio.registrarManual(USUARIO,
            new ManualSesionRequest(1, 60, (short) 3, LocalDateTime.of(2026, 10, 24, 15, 0), null, null));

        assertThat(respuesta.fechaInicio()).isEqualTo(LocalDateTime.of(2026, 10, 24, 15, 0));
        assertThat(respuesta.fechaFin()).isEqualTo(LocalDateTime.of(2026, 10, 24, 16, 0));
    }

    @Test
    void elRegistroManualNoAceptaEstudioEnElFuturo() {
        assertThatThrownBy(() -> servicio.registrarManual(USUARIO,
            new ManualSesionRequest(1, 60, (short) 3, LocalDateTime.of(2026, 10, 27, 10, 0), null, null)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class)
            .hasMessageContaining("futuro");
    }

    @Test
    void elRegistroManualExigeUnaMateriaPropia() {
        assertThatThrownBy(() -> servicio.registrarManual(USUARIO,
            new ManualSesionRequest(99, 60, (short) 3, null, null, null)))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }

    // ---- historial y sesion en curso -------------------------------------

    @Test
    void elHistorialMuestraLasSesionesConElNombreDeLaMateria() {
        SesionEstudio manual = SesionEstudio.manual(1, AHORA_UTC.minusHours(3), AHORA_UTC.minusHours(2), 60, null, null, (short) 4);
        when(sesionRepository.findByMateriaIdInOrderByFechaInicioDesc(any())).thenReturn(List.of(manual));

        List<SesionResponse> historial = servicio.listar(USUARIO, null);

        assertThat(historial).hasSize(1);
        assertThat(historial.get(0).materiaNombre()).isEqualTo("Algebra");
        assertThat(historial.get(0).duracionMinutos()).isEqualTo(60);
    }

    @Test
    void elHistorialSinMateriasEstaVacio() {
        when(materiaRepository.findByUsuarioId(2)).thenReturn(List.of());

        assertThat(servicio.listar(2, null)).isEmpty();
    }

    @Test
    void noSePuedeFiltrarElHistorialPorUnaMateriaAjena() {
        assertThatThrownBy(() -> servicio.listar(USUARIO, 99)).isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void laSesionEnCursoSeDevuelveConLosSegundosTranscurridos() {
        SesionEstudio abierta = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 5);
        when(sesionRepository.findFirstByMateriaIdInAndEstado(any(), eq(EstadoSesion.EN_CURSO))).thenReturn(Optional.of(abierta));

        Optional<SesionResponse> enCurso = servicio.obtenerEnCurso(USUARIO);

        assertThat(enCurso).isPresent();
        assertThat(enCurso.get().segundosTranscurridos()).isEqualTo(300);
    }

    @Test
    void sinSesionAbiertaNoHayNadaEnCurso() {
        assertThat(servicio.obtenerEnCurso(USUARIO)).isEmpty();
    }

    // ---- unidad opcional (Fase A) -----------------------------------------

    private Unidad unidadDeAlgebra() {
        Unidad unidad = new Unidad("Matrices", (short) 1, null);
        ReflectionTestUtils.setField(unidad, "id", 11);
        algebra.agregarUnidad(unidad);
        return unidad;
    }

    @Test
    void elRegistroManualGuardaLaUnidadSiPerteneceALaMateria() {
        unidadDeAlgebra();

        servicio.registrarManual(USUARIO, new ManualSesionRequest(1, 60, (short) 3, null, null, null, 11));

        ArgumentCaptor<SesionEstudio> guardada = ArgumentCaptor.forClass(SesionEstudio.class);
        verify(sesionRepository).save(guardada.capture());
        assertThat(guardada.getValue().getUnidadId()).isEqualTo(11);
    }

    @Test
    void elRegistroManualRechazaUnaUnidadQueNoEsDeLaMateria() {
        unidadDeAlgebra();

        assertThatThrownBy(() -> servicio.registrarManual(USUARIO, new ManualSesionRequest(1, 60, (short) 3, null, null, null, 99)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class);
    }

    @Test
    void iniciarUnaSesionLibreGuardaLaUnidadYValidaQueSeaDeLaMateria() {
        unidadDeAlgebra();

        servicio.iniciar(USUARIO, new IniciarSesionRequest("ESTUDIO", 1, null, null, 11));
        ArgumentCaptor<SesionEstudio> guardada = ArgumentCaptor.forClass(SesionEstudio.class);
        verify(sesionRepository).save(guardada.capture());
        assertThat(guardada.getValue().getUnidadId()).isEqualTo(11);

        assertThatThrownBy(() -> servicio.iniciar(USUARIO, new IniciarSesionRequest("ESTUDIO", 1, null, null, 99)))
            .isInstanceOf(SolicitudEstudioInvalidaException.class);
    }

    @Test
    void iniciarDesdeUnaActividadTomaLaUnidadDeLaActividad() {
        actividadPendiente(); // su unidad es la 11

        servicio.iniciar(USUARIO, new IniciarSesionRequest("ESTUDIO", null, 5, null, 99)); // lo que mande el cliente se ignora

        ArgumentCaptor<SesionEstudio> guardada = ArgumentCaptor.forClass(SesionEstudio.class);
        verify(sesionRepository).save(guardada.capture());
        assertThat(guardada.getValue().getUnidadId()).isEqualTo(11);
    }

    // ---- pausar, reanudar y retomar una sesion interrumpida ---------------

    // Una sesion que empezo hace "minutosDesdeElInicio" minutos, se interrumpio hace "haceMinutos" y
    // sumo "estudiados" minutos de estudio. Queda guardada con el id 10.
    private SesionEstudio sesionInterrumpida(int minutosDesdeElInicio, int haceMinutos, int estudiados) {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, "Repasar", minutosDesdeElInicio);
        sesion.cerrar(EstadoSesion.INTERRUMPIDA, AHORA_UTC.minusMinutes(haceMinutos), estudiados);
        return sesion;
    }

    @Test
    void pausarDejaLaSesionEnPausaYCongelaElTiempo() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);

        SesionResponse respuesta = servicio.pausar(USUARIO, 10);

        assertThat(sesion.enPausa()).isTrue();
        assertThat(respuesta.enPausa()).isTrue();
        assertThat(respuesta.estado()).isEqualTo("EN_CURSO");
        assertThat(respuesta.segundosTranscurridos()).isEqualTo(1800);
    }

    @Test
    void unaSesionEnPausaNoSumaTiempoAunqueElRelojAvance() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.pausar(AHORA_UTC.minusMinutes(10)); // en pausa desde hace 10 minutos
        when(sesionRepository.findFirstByMateriaIdInAndEstado(any(), eq(EstadoSesion.EN_CURSO))).thenReturn(Optional.of(sesion));

        SesionResponse enCurso = servicio.obtenerEnCurso(USUARIO).orElseThrow();

        assertThat(enCurso.enPausa()).isTrue();
        assertThat(enCurso.segundosTranscurridos()).isEqualTo(20 * 60);
    }

    @Test
    void noSePuedePausarDosVeces() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.pausar(AHORA_UTC.minusMinutes(5));

        assertThatThrownBy(() -> servicio.pausar(USUARIO, 10))
            .isInstanceOf(SesionNoModificableException.class)
            .hasMessageContaining("pausa");
    }

    @Test
    void noSePuedePausarUnaSesionCerrada() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC, 30);

        assertThatThrownBy(() -> servicio.pausar(USUARIO, 10)).isInstanceOf(SesionNoModificableException.class);
    }

    @Test
    void reanudarContinuaSinContarLaPausa() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.pausar(AHORA_UTC.minusMinutes(10));

        SesionResponse respuesta = servicio.reanudar(USUARIO, 10);

        assertThat(sesion.enPausa()).isFalse();
        assertThat(respuesta.enPausa()).isFalse();
        assertThat(respuesta.segundosTranscurridos()).isEqualTo(20 * 60); // 30 minutos menos los 10 de pausa
    }

    @Test
    void noSePuedeReanudarUnaSesionQueNoEstaEnPausa() {
        sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);

        assertThatThrownBy(() -> servicio.reanudar(USUARIO, 10))
            .isInstanceOf(SesionNoModificableException.class)
            .hasMessageContaining("pausa");
    }

    @Test
    void lasPausasNoCuentanComoTiempoDeEstudioAlFinalizar() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 60);
        sesion.pausar(AHORA_UTC.minusMinutes(30));
        sesion.reanudar(AHORA_UTC.minusMinutes(10)); // 20 minutos de pausa

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(respuesta.duracionMinutos()).isEqualTo(40);
    }

    @Test
    void finalizarConLaSesionEnPausaNoCuentaLaPausaEnCurso() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 60);
        sesion.pausar(AHORA_UTC.minusMinutes(15));

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(respuesta.duracionMinutos()).isEqualTo(45);
        assertThat(sesion.enPausa()).isFalse();
    }

    @Test
    void interrumpirConLaSesionEnPausaGuardaElTiempoEstudiadoHastaLaPausa() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 60);
        sesion.pausar(AHORA_UTC.minusMinutes(15));

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(true));

        assertThat(respuesta.estado()).isEqualTo("INTERRUMPIDA");
        assertThat(respuesta.duracionMinutos()).isEqualTo(45);
    }

    @Test
    void enPomodoroLaPausaTampocoCuentaYElTopeDelPomodoroSeMideSobreElTiempoActivo() {
        // Empezo hace 200 minutos y estuvo 30 en pausa: 170 minutos activos, mas que los 115 de un pomodoro completo.
        SesionEstudio sesion = sesionEnCurso(ModoSesion.POMODORO, null, null, 200);
        sesion.pausar(AHORA_UTC.minusMinutes(100));
        sesion.reanudar(AHORA_UTC.minusMinutes(70));

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(respuesta.duracionMinutos()).isEqualTo(100); // 115 de pomodoro menos 15 de descansos
        assertThat(sesion.getFechaFin()).isEqualTo(AHORA_UTC.minusMinutes(200).plusMinutes(115 + 30));
    }

    @Test
    void noSePuedePausarLaSesionDeOtroUsuario() {
        sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        when(materiaRepository.findByIdAndUsuarioId(1, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.pausar(2, 10)).isInstanceOf(SesionNoEncontradaException.class);
    }

    @Test
    void retomarUnaSesionInterrumpidaLaVuelveAPonerEnCursoSinContarElTiempoParado() {
        // Empezo hace 60 minutos, estudio 50 y la interrumpio hace 10: esos 10 no cuentan.
        SesionEstudio sesion = sesionInterrumpida(60, 10, 50);

        SesionResponse respuesta = servicio.retomar(USUARIO, 10);

        assertThat(sesion.getEstado()).isEqualTo(EstadoSesion.EN_CURSO);
        assertThat(sesion.getFechaFin()).isNull();
        assertThat(sesion.getDuracionMinutos()).isNull();
        assertThat(respuesta.estado()).isEqualTo("EN_CURSO");
        assertThat(respuesta.enPausa()).isFalse();
        assertThat(respuesta.segundosTranscurridos()).isEqualTo(50 * 60);
    }

    @Test
    void retomarDescartaLaValoracionQueSeHabiaCargado() {
        SesionEstudio sesion = sesionInterrumpida(60, 10, 50);
        sesion.valorar((short) 4, true);

        servicio.retomar(USUARIO, 10);

        assertThat(sesion.getValoracion()).isNull();
        assertThat(sesion.getObjetivoCumplido()).isNull();
    }

    @Test
    void despuesDeRetomarYTerminarLaDuracionIncluyeLoEstudiadoAntes() {
        sesionInterrumpida(60, 10, 50);
        servicio.retomar(USUARIO, 10);

        SesionResponse respuesta = servicio.finalizar(USUARIO, 10, finalizarRequest(false));

        assertThat(respuesta.estado()).isEqualTo("FINALIZADA");
        assertThat(respuesta.duracionMinutos()).isEqualTo(50);
    }

    @Test
    void soloSePuedeRetomarUnaSesionInterrumpida() {
        SesionEstudio sesion = sesionEnCurso(ModoSesion.ESTUDIO, null, null, 30);
        sesion.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC.minusMinutes(5), 25);

        assertThatThrownBy(() -> servicio.retomar(USUARIO, 10))
            .isInstanceOf(SesionNoModificableException.class)
            .hasMessageContaining("interrumpida");
    }

    @Test
    void noSePuedeRetomarPasadaMasDeUnaHora() {
        sesionInterrumpida(180, 61, 100);

        assertThatThrownBy(() -> servicio.retomar(USUARIO, 10))
            .isInstanceOf(SesionNoModificableException.class)
            .hasMessageContaining("una hora");
    }

    @Test
    void noSePuedeRetomarSiYaHayOtraSesionEnCurso() {
        sesionInterrumpida(60, 10, 50);
        SesionEstudio otra = SesionEstudio.iniciar(1, null, ModoSesion.ESTUDIO, null, AHORA_UTC.minusMinutes(5));
        when(sesionRepository.findFirstByMateriaIdInAndEstado(any(), eq(EstadoSesion.EN_CURSO))).thenReturn(Optional.of(otra));

        assertThatThrownBy(() -> servicio.retomar(USUARIO, 10)).isInstanceOf(SesionEnCursoException.class);
    }

    @Test
    void noSePuedeRetomarLaSesionDeOtroUsuario() {
        sesionInterrumpida(60, 10, 50);
        when(materiaRepository.findByIdAndUsuarioId(1, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.retomar(2, 10)).isInstanceOf(SesionNoEncontradaException.class);
    }

    @Test
    void elHistorialIndicaCualesInterrumpidasTodaviaSePuedenRetomar() {
        SesionEstudio reciente = SesionEstudio.iniciar(1, null, ModoSesion.ESTUDIO, null, AHORA_UTC.minusMinutes(60));
        reciente.cerrar(EstadoSesion.INTERRUMPIDA, AHORA_UTC.minusMinutes(10), 50);
        SesionEstudio vieja = SesionEstudio.iniciar(1, null, ModoSesion.ESTUDIO, null, AHORA_UTC.minusMinutes(300));
        vieja.cerrar(EstadoSesion.INTERRUMPIDA, AHORA_UTC.minusMinutes(200), 100);
        SesionEstudio finalizada = SesionEstudio.iniciar(1, null, ModoSesion.ESTUDIO, null, AHORA_UTC.minusMinutes(40));
        finalizada.cerrar(EstadoSesion.FINALIZADA, AHORA_UTC.minusMinutes(5), 35);
        when(sesionRepository.findByMateriaIdInOrderByFechaInicioDesc(any())).thenReturn(List.of(finalizada, reciente, vieja));

        List<SesionResponse> historial = servicio.listar(USUARIO, null);

        assertThat(historial).extracting(SesionResponse::sePuedeRetomar).containsExactly(false, true, false);
    }
}
