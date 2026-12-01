package com.saap.common.excepcion;

import com.saap.common.dto.ErrorResponse;
import com.saap.material.excepcion.IndexadoEnCursoException;
import com.saap.material.excepcion.MaterialNoIndexableException;
import com.saap.material.rag.CorpusNoDisponibleException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;

// Traduccion de errores de concurrencia (Fase B, R4). Sin base real: se arman las excepciones a mano.
class ManejadorGlobalExcepcionesTest {

    private final ManejadorGlobalExcepciones manejador = new ManejadorGlobalExcepciones();

    @Test
    void unConflictoDeVersionDelPlanEsUn409ConUnMensajeClaro() {
        ResponseEntity<ErrorResponse> respuesta = manejador.conflictoDeVersion(
            new ObjectOptimisticLockingFailureException("com.saap.planificacion.model.PlanEstudio", 7));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody().codigo()).isEqualTo("PLAN_MODIFICADO");
        assertThat(respuesta.getBody().mensaje()).isEqualTo("El plan cambió mientras lo modificabas; recargá e intentá de nuevo.");
    }

    @Test
    void dosConfirmarSimultaneosNoDicenQueHayQueArchivarDatos() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("no se pudo guardar",
            new RuntimeException("ERROR: duplicate key value violates unique constraint \"uq_plan_activo_por_usuario\""));

        ResponseEntity<ErrorResponse> respuesta = manejador.datosEnUso(ex);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody().codigo()).isEqualTo("PLAN_ACTIVO_EXISTENTE");
        assertThat(respuesta.getBody().mensaje()).doesNotContain("Archiv");
    }

    @Test
    void otrasViolacionesSiguenDiciendoQueLosDatosEstanEnUso() {
        ResponseEntity<ErrorResponse> respuesta = manejador.datosEnUso(
            new DataIntegrityViolationException("x", new RuntimeException("viola la restriccion de clave foranea")));

        assertThat(respuesta.getBody().codigo()).isEqualTo("DATOS_EN_USO");
    }

    // ---- corpus de conocimiento ----

    @Test
    void unMaterialSinTextoEsUn409() {
        ResponseEntity<ErrorResponse> respuesta = manejador.materialNoIndexable(new MaterialNoIndexableException("No se puede agregar un video"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody().codigo()).isEqualTo("MATERIAL_NO_INDEXABLE");
        assertThat(respuesta.getBody().mensaje()).contains("video");
    }

    @Test
    void agregarDosVecesElMismoMaterialALaVezEsUn409() {
        ResponseEntity<ErrorResponse> respuesta = manejador.indexadoEnCurso(new IndexadoEnCursoException());

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(respuesta.getBody().codigo()).isEqualTo("INDEXADO_EN_CURSO");
    }

    @Test
    void siQdrantNoRespondeElErrorEsUn503ClaroEnEspanolConElDetalle() {
        ResponseEntity<ErrorResponse> respuesta = manejador.corpusNoDisponible(new CorpusNoDisponibleException("No se pudo comunicar con Qdrant en http://localhost:6333"));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(respuesta.getBody().codigo()).isEqualTo("CORPUS_NO_DISPONIBLE");
        assertThat(respuesta.getBody().mensaje()).contains("biblioteca del asistente").contains("Qdrant");
        assertThat(respuesta.getBody().detalles()).containsExactly("No se pudo comunicar con Qdrant en http://localhost:6333");
    }
}
