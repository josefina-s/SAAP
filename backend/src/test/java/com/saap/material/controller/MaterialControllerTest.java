package com.saap.material.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.saap.material.dto.MaterialResponse;
import com.saap.material.excepcion.MaterialNoIndexableException;
import com.saap.material.rag.CorpusNoDisponibleException;
import com.saap.material.rag.IndexadorMaterial;
import com.saap.material.service.MaterialService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

// El controlador decide cuando se indexa: subir solo guarda; agregar al corpus es una accion aparte
// (o la casilla opcional del alta). Servicios simulados: se prueba solo quien llama a quien.
class MaterialControllerTest {

    private static final Integer USUARIO = 7;

    private final MaterialService materialService = mock(MaterialService.class);
    private final IndexadorMaterial indexador = mock(IndexadorMaterial.class);
    private final MaterialController controlador = new MaterialController(materialService, indexador);
    private final MockMultipartFile archivo = new MockMultipartFile("archivo", "apunte.txt", "text/plain", "hola".getBytes());

    private MaterialResponse respuesta(String id, String tipo, String indexado) {
        return new MaterialResponse(id, 5, null, tipo, "Apunte", null, List.of(), null, null, indexado, null, null, true, null);
    }

    private ResponseEntity<MaterialResponse> subir(boolean agregarAlCorpus) {
        return controlador.crear(USUARIO, 5, null, "ARCHIVO", "Apunte", null, null, null, archivo, agregarAlCorpus);
    }

    @Test
    void subirUnArchivoNoLoIndexaSolo() {
        when(materialService.crear(eq(USUARIO), any(), any())).thenReturn(respuesta("m1", "ARCHIVO", "SIN_INDEXAR"));

        ResponseEntity<MaterialResponse> creado = subir(false);

        assertThat(creado.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creado.getBody().indexado()).isEqualTo("SIN_INDEXAR");
        verifyNoInteractions(indexador);
    }

    @Test
    void conLaCasillaMarcadaSeAgregaAlCorpusDespuesDeGuardar() {
        when(materialService.crear(eq(USUARIO), any(), any())).thenReturn(respuesta("m1", "ARCHIVO", "SIN_INDEXAR"));
        when(indexador.agregarAlCorpus(USUARIO, "m1")).thenReturn(respuesta("m1", "ARCHIVO", "EN_CORPUS"));

        ResponseEntity<MaterialResponse> creado = subir(true);

        assertThat(creado.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creado.getBody().indexado()).isEqualTo("EN_CORPUS");
    }

    @Test
    void siElAgregadoFallaLaSubidaNoFallaYElMaterialQuedaGuardado() {
        when(materialService.crear(eq(USUARIO), any(), any())).thenReturn(respuesta("m1", "ARCHIVO", "SIN_INDEXAR"));
        when(indexador.agregarAlCorpus(USUARIO, "m1")).thenThrow(new CorpusNoDisponibleException("Qdrant caido"));

        ResponseEntity<MaterialResponse> creado = subir(true);

        assertThat(creado.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(creado.getBody().id()).isEqualTo("m1");
        assertThat(creado.getBody().indexado()).isEqualTo("SIN_INDEXAR");
    }

    @Test
    void conLaCasillaMarcadaPeroUnFormatoQueNoSeLeeLaSubidaTampocoFalla() {
        when(materialService.crear(eq(USUARIO), any(), any())).thenReturn(respuesta("m1", "ARCHIVO", "SIN_INDEXAR"));
        when(indexador.agregarAlCorpus(USUARIO, "m1")).thenThrow(new MaterialNoIndexableException("xlsx no"));

        assertThat(subir(true).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void unEnlaceConLaCasillaMarcadaNoIntentaIndexar() {
        when(materialService.crear(eq(USUARIO), any(), any())).thenReturn(respuesta("e1", "ENLACE", null));

        controlador.crear(USUARIO, 5, null, "ENLACE", "Docs", null, "https://docs.example.com", null, null, true);

        verify(indexador, never()).agregarAlCorpus(any(), anyString());
    }

    @Test
    void agregarYQuitarActuanSobreElUsuarioAutenticado() {
        when(indexador.agregarAlCorpus(USUARIO, "m1")).thenReturn(respuesta("m1", "ARCHIVO", "EN_CORPUS"));
        when(indexador.quitarDelCorpus(USUARIO, "m1")).thenReturn(respuesta("m1", "ARCHIVO", "SIN_INDEXAR"));

        assertThat(controlador.agregarAlCorpus(USUARIO, "m1").indexado()).isEqualTo("EN_CORPUS");
        assertThat(controlador.quitarDelCorpus(USUARIO, "m1").indexado()).isEqualTo("SIN_INDEXAR");
        verify(indexador).agregarAlCorpus(USUARIO, "m1");
        verify(indexador).quitarDelCorpus(USUARIO, "m1");
    }

    @Test
    void unaFallaDelCorpusAlAgregarLlegaAlManejadorDeErrores() {
        when(indexador.agregarAlCorpus(USUARIO, "m1")).thenThrow(new CorpusNoDisponibleException("Qdrant caido"));

        assertThatThrownBy(() -> controlador.agregarAlCorpus(USUARIO, "m1")).isInstanceOf(CorpusNoDisponibleException.class);
    }
}
