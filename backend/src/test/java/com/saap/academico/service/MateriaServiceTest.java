package com.saap.academico.service;

import com.saap.academico.dto.EvaluacionRequest;
import com.saap.academico.dto.FechaEvaluacionRequest;
import com.saap.academico.dto.HorasUnidadRequest;
import com.saap.academico.dto.MateriaRequest;
import com.saap.academico.dto.MateriaResponse;
import com.saap.academico.dto.NotaEvaluacionRequest;
import com.saap.academico.dto.NuevaUnidadRequest;
import com.saap.academico.dto.NotaFinalRequest;
import com.saap.academico.dto.ProgresoUnidadRequest;
import com.saap.academico.dto.UnidadRequest;
import com.saap.academico.excepcion.EstadoFinalInvalidoException;
import com.saap.academico.excepcion.EvaluacionNoEncontradaException;
import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.excepcion.TipoEvaluacionInvalidoException;
import com.saap.academico.excepcion.UnidadNoEncontradaException;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.TipoEvaluacion;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.material.service.MaterialService;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Tests de CU-02 (gestion de materias) con el repositorio simulado.
@ExtendWith(MockitoExtension.class)
class MateriaServiceTest {

    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private MaterialService materialService;
    @Mock
    private ActividadPlanificadaRepository actividadRepository;

    private MateriaService crearServicio() {
        return new MateriaService(materiaRepository, materialService, actividadRepository);
    }

    private MateriaRequest requestConUnidadYEvaluacion() {
        return new MateriaRequest(
            "Analisis Matematico II",
            "Gaston Addati",
            (short) 3,
            "2026-2C",
            List.of(new UnidadRequest("Integrales", (short) 1)),
            List.of(new EvaluacionRequest("PARCIAL", "Primer parcial", LocalDate.of(2026, 11, 20), (short) 50))
        );
    }

    @Test
    void crearUnaMateriaConUnidadesYEvaluacionesLasGuardaJuntas() {
        when(materiaRepository.save(any(Materia.class))).thenAnswer(invocacion -> invocacion.getArgument(0));

        MateriaResponse respuesta = crearServicio().crear(1, requestConUnidadYEvaluacion());

        assertThat(respuesta.nombre()).isEqualTo("Analisis Matematico II");
        assertThat(respuesta.unidades()).hasSize(1);
        assertThat(respuesta.evaluaciones()).hasSize(1);
        assertThat(respuesta.evaluaciones().get(0).tipo()).isEqualTo("PARCIAL");
    }

    @Test
    void crearConUnTipoDeEvaluacionInvalidoFalla() {
        MateriaRequest request = new MateriaRequest(
            "Analisis Matematico II", null, null, null,
            List.of(),
            List.of(new EvaluacionRequest("RECUPERATORIO", "Recuperatorio", LocalDate.of(2026, 12, 1), null))
        );

        assertThatThrownBy(() -> crearServicio().crear(1, request))
            .isInstanceOf(TipoEvaluacionInvalidoException.class);
    }

    @Test
    void obtenerUnaMateriaDeOtroUsuarioFalla() {
        when(materiaRepository.findByIdAndUsuarioId(5, 1)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().obtener(1, 5))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void archivarMarcaLaMateriaComoArchivada() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        when(materiaRepository.findByIdAndUsuarioId(1, 1)).thenReturn(Optional.of(materia));

        MateriaResponse respuesta = crearServicio().archivar(1, 1);

        assertThat(respuesta.archivada()).isTrue();
    }

    @Test
    void registrarNotaFinalConEstadoInvalidoFalla() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        when(materiaRepository.findByIdAndUsuarioId(1, 1)).thenReturn(Optional.of(materia));

        assertThatThrownBy(() ->
            crearServicio().registrarNotaFinal(1, 1, new NotaFinalRequest(BigDecimal.valueOf(8), "CURSANDO"))
        ).isInstanceOf(EstadoFinalInvalidoException.class);
    }

    @Test
    void registrarNotaFinalConEstadoValidoActualizaLaMateria() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        when(materiaRepository.findByIdAndUsuarioId(1, 1)).thenReturn(Optional.of(materia));

        MateriaResponse respuesta = crearServicio()
            .registrarNotaFinal(1, 1, new NotaFinalRequest(BigDecimal.valueOf(8), "APROBADA"));

        assertThat(respuesta.estado()).isEqualTo("APROBADA");
        assertThat(respuesta.notaFinal()).isEqualTo(BigDecimal.valueOf(8));
    }

    // Materia 1 del usuario 1, con la unidad 11 y la evaluacion 101 (ids como si vinieran de la base).
    private Materia materiaConUnidadYEvaluacion() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        Unidad unidad = new Unidad("Cinematica", (short) 1);
        ReflectionTestUtils.setField(unidad, "id", 11);
        materia.agregarUnidad(unidad);
        Evaluacion evaluacion = new Evaluacion(TipoEvaluacion.PARCIAL, "Primer parcial", LocalDate.of(2026, 11, 20), (short) 5);
        ReflectionTestUtils.setField(evaluacion, "id", 101);
        materia.agregarEvaluacion(evaluacion);
        when(materiaRepository.findByIdAndUsuarioId(1, 1)).thenReturn(Optional.of(materia));
        return materia;
    }

    @Test
    void actualizarElProgresoDeUnaUnidadLoGuarda() {
        materiaConUnidadYEvaluacion();

        MateriaResponse respuesta = crearServicio().actualizarProgresoUnidad(1, 1, 11, new ProgresoUnidadRequest((short) 60));

        assertThat(respuesta.unidades().get(0).progreso()).isEqualTo((short) 60);
    }

    @Test
    void actualizarElProgresoDeUnaUnidadInexistenteFalla() {
        materiaConUnidadYEvaluacion();

        assertThatThrownBy(() -> crearServicio().actualizarProgresoUnidad(1, 1, 999, new ProgresoUnidadRequest((short) 60)))
            .isInstanceOf(UnidadNoEncontradaException.class);
    }

    @Test
    void actualizarElProgresoEnUnaMateriaDeOtroUsuarioFalla() {
        when(materiaRepository.findByIdAndUsuarioId(1, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().actualizarProgresoUnidad(2, 1, 11, new ProgresoUnidadRequest((short) 60)))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void registrarLaNotaDeUnaEvaluacionLaGuarda() {
        materiaConUnidadYEvaluacion();

        MateriaResponse respuesta = crearServicio().registrarNotaEvaluacion(1, 1, 101, new NotaEvaluacionRequest(BigDecimal.valueOf(7.5)));

        assertThat(respuesta.evaluaciones().get(0).nota()).isEqualByComparingTo("7.5");
    }

    @Test
    void registrarLaNotaDeUnaEvaluacionInexistenteFalla() {
        materiaConUnidadYEvaluacion();

        assertThatThrownBy(() -> crearServicio().registrarNotaEvaluacion(1, 1, 999, new NotaEvaluacionRequest(BigDecimal.valueOf(7))))
            .isInstanceOf(EvaluacionNoEncontradaException.class);
    }

    @Test
    void borrarUnaMateriaBorraTambienSuMaterialDeEstudio() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        when(materiaRepository.findByIdAndUsuarioId(5, 1)).thenReturn(Optional.of(materia));

        crearServicio().eliminar(1, 5);

        verify(materiaRepository).delete(materia);
        verify(materialService).eliminarDeMateria(1, 5); // MongoDB no borra en cascada
    }

    @Test
    void borrarLaMateriaDeOtroUsuarioNoTocaElMaterial() {
        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().eliminar(2, 5)).isInstanceOf(MateriaNoEncontradaException.class);
        verifyNoInteractions(materialService);
    }

    // ---- unidades: agregar y eliminar ------------------------------------------------

    private Materia materiaConUnidades(String... nombres) {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        ReflectionTestUtils.setField(materia, "id", 5);
        short orden = 1;
        int id = 10;
        for (String nombre : nombres) {
            Unidad unidad = new Unidad(nombre, orden++);
            ReflectionTestUtils.setField(unidad, "id", id++);
            materia.agregarUnidad(unidad);
        }
        when(materiaRepository.findByIdAndUsuarioId(5, 1)).thenReturn(Optional.of(materia));
        return materia;
    }

    @Test
    void agregarUnaUnidadLaPoneAlFinalConAvanceCero() {
        materiaConUnidades("Cinematica", "Dinamica");
        when(materiaRepository.saveAndFlush(any(Materia.class))).thenAnswer(i -> i.getArgument(0));

        MateriaResponse respuesta = crearServicio().agregarUnidad(1, 5, new NuevaUnidadRequest("  Energia  "));

        assertThat(respuesta.unidades()).hasSize(3);
        assertThat(respuesta.unidades().get(2).nombre()).isEqualTo("Energia"); // sin espacios sobrantes
        assertThat(respuesta.unidades().get(2).orden()).isEqualTo((short) 3);
        assertThat(respuesta.unidades().get(2).progreso()).isEqualTo((short) 0);
    }

    @Test
    void agregarLaPrimeraUnidadDeUnaMateriaSinUnidadesEmpiezaEnUno() {
        materiaConUnidades();
        when(materiaRepository.saveAndFlush(any(Materia.class))).thenAnswer(i -> i.getArgument(0));

        MateriaResponse respuesta = crearServicio().agregarUnidad(1, 5, new NuevaUnidadRequest("Introduccion"));

        assertThat(respuesta.unidades().get(0).orden()).isEqualTo((short) 1);
    }

    @Test
    void agregarUnaEvaluacionLaGuardaEnLaMateriaSinNota() {
        materiaConUnidades("Cinematica");
        when(materiaRepository.saveAndFlush(any(Materia.class))).thenAnswer(i -> i.getArgument(0));

        MateriaResponse respuesta = crearServicio().agregarEvaluacion(1, 5,
            new EvaluacionRequest("PARCIAL", "  Segundo parcial  ", LocalDate.of(2026, 12, 1), (short) 8));

        assertThat(respuesta.evaluaciones()).hasSize(1);
        assertThat(respuesta.evaluaciones().get(0).titulo()).isEqualTo("Segundo parcial"); // sin espacios sobrantes
        assertThat(respuesta.evaluaciones().get(0).fecha()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(respuesta.evaluaciones().get(0).nota()).isNull();
    }

    @Test
    void agregarUnaEvaluacionConUnTipoQueNoExisteFalla() {
        materiaConUnidades("Cinematica");

        assertThatThrownBy(() -> crearServicio().agregarEvaluacion(1, 5,
            new EvaluacionRequest("EXAMEN_RARO", "Algo", LocalDate.of(2026, 12, 1), null)))
            .isInstanceOf(TipoEvaluacionInvalidoException.class);
    }

    @Test
    void agregarUnaEvaluacionALaMateriaDeOtroUsuarioFalla() {
        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().agregarEvaluacion(2, 5,
            new EvaluacionRequest("PARCIAL", "Parcial", LocalDate.of(2026, 12, 1), null)))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }

    @Test
    void agregarUnaUnidadALaMateriaDeOtroUsuarioFalla() {
        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().agregarUnidad(2, 5, new NuevaUnidadRequest("X")))
            .isInstanceOf(MateriaNoEncontradaException.class);
        verify(materiaRepository, never()).saveAndFlush(any());
    }

    @Test
    void eliminarUnaUnidadLimpiaElPlanElMaterialYRenumeraLasQueQuedan() {
        Materia materia = materiaConUnidades("Cinematica", "Dinamica", "Energia");

        MateriaResponse respuesta = crearServicio().eliminarUnidad(1, 5, 11); // Dinamica

        assertThat(respuesta.unidades()).extracting(u -> u.nombre()).containsExactly("Cinematica", "Energia");
        assertThat(respuesta.unidades()).extracting(u -> u.orden()).containsExactly((short) 1, (short) 2); // sin huecos
        verify(actividadRepository).eliminarPendientesDeUnidad(11); // las sesiones por hacer se quitan del plan
        verify(actividadRepository).quitarUnidad(11);                // las ya registradas quedan sin unidad
        verify(materialService).eliminarDeUnidad(1, 5, 11);          // y su material se borra
        assertThat(materia.getUnidades()).hasSize(2);
    }

    @Test
    void eliminarUnaUnidadInexistenteNoBorraNada() {
        materiaConUnidades("Cinematica");

        assertThatThrownBy(() -> crearServicio().eliminarUnidad(1, 5, 999))
            .isInstanceOf(UnidadNoEncontradaException.class);
        verifyNoInteractions(actividadRepository, materialService);
    }

    @Test
    void eliminarLaUnidadDeLaMateriaDeOtroUsuarioFalla() {
        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().eliminarUnidad(2, 5, 10)).isInstanceOf(MateriaNoEncontradaException.class);
        verifyNoInteractions(actividadRepository, materialService);
    }

    // ---- evaluaciones: cambiar la fecha y eliminar --------------------------------------

    private Materia materiaConEvaluaciones() {
        Materia materia = new Materia(1, "Fisica I", null, null, null);
        ReflectionTestUtils.setField(materia, "id", 5);
        Evaluacion parcial = new Evaluacion(TipoEvaluacion.PARCIAL, "Parcial 1", LocalDate.of(2026, 11, 20), (short) 8);
        ReflectionTestUtils.setField(parcial, "id", 30);
        Evaluacion fin = new Evaluacion(TipoEvaluacion.FINAL, "Final", LocalDate.of(2026, 12, 15), (short) 10);
        ReflectionTestUtils.setField(fin, "id", 31);
        materia.agregarEvaluacion(parcial);
        materia.agregarEvaluacion(fin);
        when(materiaRepository.findByIdAndUsuarioId(5, 1)).thenReturn(Optional.of(materia));
        return materia;
    }

    @Test
    void cambiarLaFechaDeUnaEvaluacionSoloModificaEsaEvaluacion() {
        materiaConEvaluaciones();

        MateriaResponse respuesta = crearServicio().actualizarFechaEvaluacion(1, 5, 30, new FechaEvaluacionRequest(LocalDate.of(2026, 11, 27)));

        assertThat(respuesta.evaluaciones().get(0).fecha()).isEqualTo(LocalDate.of(2026, 11, 27));
        assertThat(respuesta.evaluaciones().get(1).fecha()).isEqualTo(LocalDate.of(2026, 12, 15)); // la otra no cambia
        verifyNoInteractions(actividadRepository); // el plan no se toca solo: se replanifica a pedido
    }

    @Test
    void cambiarLaFechaDeUnaEvaluacionInexistenteFalla() {
        materiaConEvaluaciones();

        assertThatThrownBy(() -> crearServicio().actualizarFechaEvaluacion(1, 5, 999, new FechaEvaluacionRequest(LocalDate.of(2026, 11, 27))))
            .isInstanceOf(EvaluacionNoEncontradaException.class);
    }

    @Test
    void eliminarUnaEvaluacionQuitaSusSesionesPendientesDelPlan() {
        Materia materia = materiaConEvaluaciones();

        MateriaResponse respuesta = crearServicio().eliminarEvaluacion(1, 5, 30);

        assertThat(respuesta.evaluaciones()).extracting(e -> e.titulo()).containsExactly("Final");
        verify(actividadRepository).eliminarPendientesDeEvaluacion(30); // lo que faltaba por estudiar para ese parcial
        verify(actividadRepository).quitarEvaluacion(30);                // lo ya registrado queda en el historial
        assertThat(materia.getEvaluaciones()).hasSize(1);
    }

    @Test
    void eliminarUnaEvaluacionInexistenteNoTocaNadaDelPlan() {
        materiaConEvaluaciones();

        assertThatThrownBy(() -> crearServicio().eliminarEvaluacion(1, 5, 999)).isInstanceOf(EvaluacionNoEncontradaException.class);
        verifyNoInteractions(actividadRepository);
    }

    @Test
    void lasEvaluacionesDeLaMateriaDeOtroUsuarioNoSeEditanNiSeBorran() {
        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> crearServicio().actualizarFechaEvaluacion(2, 5, 30, new FechaEvaluacionRequest(LocalDate.of(2026, 11, 27))))
            .isInstanceOf(MateriaNoEncontradaException.class);
        assertThatThrownBy(() -> crearServicio().eliminarEvaluacion(2, 5, 30)).isInstanceOf(MateriaNoEncontradaException.class);
        verifyNoInteractions(actividadRepository);
    }

    // ---- horas estimadas de una unidad (dato opcional del motor de planificacion) ----

    @Test
    void lasHorasEstimadasSonOpcionalesAlCrearLaMateria() {
        when(materiaRepository.save(any(Materia.class))).thenAnswer(i -> i.getArgument(0));
        MateriaRequest request = new MateriaRequest("Fisica", null, (short) 3, null,
            List.of(new UnidadRequest("Cinematica", (short) 1, new BigDecimal("8.5")), new UnidadRequest("Dinamica", (short) 2)),
            List.of());

        MateriaResponse respuesta = crearServicio().crear(1, request);

        assertThat(respuesta.unidades().get(0).horasEstimadas()).isEqualByComparingTo("8.5");
        assertThat(respuesta.unidades().get(1).horasEstimadas()).isNull();
    }

    @Test
    void agregarUnaUnidadConHorasEstimadasLasGuarda() {
        materiaConUnidades("Cinematica");
        when(materiaRepository.saveAndFlush(any(Materia.class))).thenAnswer(i -> i.getArgument(0));

        MateriaResponse respuesta = crearServicio().agregarUnidad(1, 5, new NuevaUnidadRequest("Energia", new BigDecimal("4")));

        assertThat(respuesta.unidades().get(1).horasEstimadas()).isEqualByComparingTo("4");
    }

    @Test
    void cambiarLasHorasEstimadasDeUnaUnidadYBorrarlas() {
        materiaConUnidades("Cinematica", "Dinamica");

        MateriaResponse conHoras = crearServicio().actualizarHorasUnidad(1, 5, 11, new HorasUnidadRequest(new BigDecimal("7.5")));
        assertThat(conHoras.unidades().get(1).horasEstimadas()).isEqualByComparingTo("7.5");
        assertThat(conHoras.unidades().get(0).horasEstimadas()).isNull(); // las otras no se tocan

        MateriaResponse sinHoras = crearServicio().actualizarHorasUnidad(1, 5, 11, new HorasUnidadRequest(null));
        assertThat(sinHoras.unidades().get(1).horasEstimadas()).isNull();
    }

    @Test
    void cambiarLasHorasDeUnaUnidadInexistenteOAjenaFalla() {
        materiaConUnidades("Cinematica");
        assertThatThrownBy(() -> crearServicio().actualizarHorasUnidad(1, 5, 999, new HorasUnidadRequest(new BigDecimal("3"))))
            .isInstanceOf(UnidadNoEncontradaException.class);

        when(materiaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> crearServicio().actualizarHorasUnidad(2, 5, 10, new HorasUnidadRequest(new BigDecimal("3"))))
            .isInstanceOf(MateriaNoEncontradaException.class);
    }
}
