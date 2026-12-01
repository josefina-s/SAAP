package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.saap.material.dto.MaterialResponse;
import com.saap.material.excepcion.IndexadoEnCursoException;
import com.saap.material.excepcion.MaterialNoEncontradoException;
import com.saap.material.excepcion.MaterialNoIndexableException;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EnlaceMaterial;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.Material;
import com.saap.material.model.TipoMaterial;
import com.saap.material.repository.MaterialRepository;
import com.saap.material.service.AlmacenArchivos;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

// El indexador agrega un material al corpus (extraer el texto, fragmentarlo, calcular los embeddings
// y guardarlos) o lo quita, solo cuando el estudiante lo pide. El repositorio de materiales y el
// extractor estan simulados; los embeddings y el corpus son los de memoria (sin red) y el almacen
// de archivos es el real, sobre una carpeta temporal.
class IndexadorMaterialTest {

    private static final Integer USUARIO = 1;
    private static final Integer OTRO_USUARIO = 2;
    private static final Integer MATERIA = 5;
    private static final Integer UNIDAD = 11;
    private static final String TEXTO = "La derivada de una funcion mide la tasa de cambio.\n\nEl limite describe el comportamiento cerca de un punto.";

    @TempDir
    Path carpeta;

    private MaterialRepository materialRepository;
    private AlmacenVectorialEnMemoria corpus;
    private ExtractorTexto extractor;
    private ProveedorEmbeddings embeddings;
    private AlmacenArchivos almacen;
    private IndexadorMaterial indexador;

    @BeforeEach
    void preparar() {
        materialRepository = mock(MaterialRepository.class);
        corpus = new AlmacenVectorialEnMemoria();
        // CALLS_REAL_METHODS: extraerConAviso (metodo con cuerpo en la interfaz) llama a extraer, que si esta simulado
        extractor = mock(ExtractorTexto.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        when(extractor.soporta("txt")).thenReturn(true);
        when(extractor.soporta("pdf")).thenReturn(true);
        embeddings = new EmbeddingsSimulado();
        almacen = new AlmacenArchivos(carpeta.toString());
        indexador = new IndexadorMaterial(materialRepository, corpus, almacen, List.of(extractor), embeddings);

        when(materialRepository.save(any(Material.class))).thenAnswer(i -> i.getArgument(0));
        when(extractor.extraer(any(), any())).thenReturn(TEXTO);
    }

    // ---- helpers ----------------------------------------------------------

    // Un material de tipo ARCHIVO cuyo archivo existe de verdad en el almacen (recien subido: SIN_INDEXAR).
    private Material archivo(String id, String extension) throws IOException {
        String ruta = "1/5/" + id + "." + extension;
        Files.createDirectories(carpeta.resolve("1/5"));
        Files.writeString(carpeta.resolve(ruta), "contenido");
        Material material = new Material(USUARIO, MATERIA, UNIDAD, TipoMaterial.ARCHIVO, "Apunte " + id, LocalDateTime.of(2026, 11, 1, 12, 0), new ArrayList<>());
        ReflectionTestUtils.setField(material, "id", id);
        material.setArchivo(new ArchivoMaterial("apunte." + extension, extension, "text/plain", 1, ruta));
        material.marcarIndexado(EstadoIndexado.SIN_INDEXAR, null, null);
        when(materialRepository.findByIdAndUsuarioId(id, USUARIO)).thenReturn(Optional.of(material));
        return material;
    }

    private Material enlace(String id, TipoMaterial tipo) {
        Material material = new Material(USUARIO, MATERIA, null, tipo, "Enlace " + id, LocalDateTime.of(2026, 11, 1, 12, 0), new ArrayList<>());
        ReflectionTestUtils.setField(material, "id", id);
        material.setEnlace(new EnlaceMaterial("https://ejemplo.com/v", "ejemplo.com", null));
        when(materialRepository.findByIdAndUsuarioId(id, USUARIO)).thenReturn(Optional.of(material));
        return material;
    }

    private List<FragmentoEncontrado> buscar(String pregunta) {
        return corpus.buscar(USUARIO, null, embeddings.generar(List.of(pregunta)).get(0), embeddings.modelo(), 10, 0.0);
    }

    // ---- agregar al corpus: camino feliz --------------------------------------------------------

    @Test
    void agregarGuardaLosFragmentosEnElCorpusYMarcaEnCorpus() throws IOException {
        archivo("m1", "txt");

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        assertThat(respuesta.indexadoMotivo()).isNull();
        assertThat(respuesta.cantidadFragmentos()).isEqualTo(1); // el texto de ejemplo entra en un solo fragmento
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo(1);
        FragmentoEncontrado f = buscar("derivada de una funcion").get(0);
        assertThat(f.materialId()).isEqualTo("m1");
        assertThat(f.titulo()).isEqualTo("Apunte m1");
        assertThat(f.materiaId()).isEqualTo(MATERIA);
        assertThat(f.unidadId()).isEqualTo(UNIDAD);
        assertThat(f.orden()).isZero();
        assertThat(f.texto()).contains("derivada").contains("limite");
    }

    @Test
    void unTextoLargoSeGuardaEnVariosFragmentosNumerados() throws IOException {
        archivo("m1", "txt");
        when(extractor.extraer(any(), any())).thenReturn((TEXTO + "\n\n").repeat(40));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.cantidadFragmentos()).isGreaterThan(1);
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo((long) respuesta.cantidadFragmentos());
        assertThat(respuesta.indexable()).isTrue();
    }

    @Test
    void agregarDosVecesElMismoMaterialReemplazaLosFragmentosYNoLosDuplica() throws IOException {
        archivo("m1", "txt");
        when(extractor.extraer(any(), any())).thenReturn((TEXTO + "\n\n").repeat(40));
        long primera = indexador.agregarAlCorpus(USUARIO, "m1").cantidadFragmentos();

        long segunda = indexador.agregarAlCorpus(USUARIO, "m1").cantidadFragmentos();

        assertThat(segunda).isEqualTo(primera);
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo(primera);
    }

    @Test
    void alReagregarSeReemplazaElTextoViejoPorElNuevo() throws IOException {
        archivo("m1", "txt");
        indexador.agregarAlCorpus(USUARIO, "m1");
        when(extractor.extraer(any(), any())).thenReturn("La integral calcula el area bajo una curva");

        indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(buscar("integral area curva")).extracting(FragmentoEncontrado::texto).containsExactly("La integral calcula el area bajo una curva");
    }

    @Test
    void pasaPorElEstadoIndexandoMientrasTrabaja() throws IOException {
        Material material = archivo("m1", "txt");
        AtomicReference<EstadoIndexado> durante = new AtomicReference<>();
        when(extractor.extraer(any(), any())).thenAnswer(i -> {
            durante.set(material.getIndexado());
            return TEXTO;
        });

        indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(durante.get()).isEqualTo(EstadoIndexado.INDEXANDO);
        assertThat(material.getIndexado()).isEqualTo(EstadoIndexado.EN_CORPUS);
    }

    // ---- agregar: lo que no se puede ------------------------------------------------------------------

    @Test
    void unVideoOUnEnlaceNoSePuedenAgregarAlCorpus() {
        enlace("v1", TipoMaterial.VIDEO);
        enlace("e1", TipoMaterial.ENLACE);

        assertThatThrownBy(() -> indexador.agregarAlCorpus(USUARIO, "v1")).isInstanceOf(MaterialNoIndexableException.class)
            .hasMessageContaining("videos y enlaces");
        assertThatThrownBy(() -> indexador.agregarAlCorpus(USUARIO, "e1")).isInstanceOf(MaterialNoIndexableException.class);
        verifyNoInteractions(extractor);
        assertThat(corpus.contarDeUsuario(USUARIO)).isZero();
    }

    @Test
    void unFormatoQueNoSeLeeNoSePuedeAgregarYNoCambiaElEstado() throws IOException {
        Material excel = archivo("x1", "xlsx");

        assertThatThrownBy(() -> indexador.agregarAlCorpus(USUARIO, "x1")).isInstanceOf(MaterialNoIndexableException.class)
            .hasMessageContaining(".xlsx");
        assertThat(excel.getIndexado()).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        verify(materialRepository, never()).save(any());
    }

    @Test
    void unMaterialInexistenteOAjenoDa404() {
        when(materialRepository.findByIdAndUsuarioId("ajeno", OTRO_USUARIO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> indexador.agregarAlCorpus(OTRO_USUARIO, "ajeno")).isInstanceOf(MaterialNoEncontradoException.class);
        assertThatThrownBy(() -> indexador.quitarDelCorpus(OTRO_USUARIO, "ajeno")).isInstanceOf(MaterialNoEncontradoException.class);
    }

    @Test
    void elMismoMaterialNoSePuedeAgregarDosVecesALaVez() throws IOException {
        archivo("m1", "txt");
        AtomicReference<Throwable> segundoIntento = new AtomicReference<>();
        // mientras se extrae el texto, llega otro pedido para el mismo material
        when(extractor.extraer(any(), any())).thenAnswer(i -> {
            try {
                indexador.agregarAlCorpus(USUARIO, "m1");
            } catch (RuntimeException ex) {
                segundoIntento.set(ex);
            }
            return TEXTO;
        });

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(segundoIntento.get()).isInstanceOf(IndexadoEnCursoException.class);
        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo(1);
    }

    @Test
    void despuesDeTerminarSePuedeVolverAAgregar() throws IOException {
        archivo("m1", "txt");

        indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(indexador.agregarAlCorpus(USUARIO, "m1").indexado()).isEqualTo("EN_CORPUS");
    }

    @Test
    void unEstadoIndexandoQueQuedoColgadoPorUnaCaidaSePuedeReintentar() throws IOException {
        Material material = archivo("m1", "txt");
        material.marcarIndexado(EstadoIndexado.INDEXANDO, null, null); // el backend se cayo a la mitad

        assertThat(indexador.agregarAlCorpus(USUARIO, "m1").indexado()).isEqualTo("EN_CORPUS");
    }

    // ---- agregar: fallas --------------------------------------------------------------------------------

    @Test
    void siFallanLosEmbeddingsQuedaEnErrorConElMotivoYFueraDelCorpus() throws IOException {
        Material material = archivo("m1", "txt");
        ProveedorEmbeddings roto = mock(ProveedorEmbeddings.class);
        when(roto.generar(any())).thenThrow(new EmbeddingsNoDisponibleException("No hay API key de OpenAI configurada"));
        IndexadorMaterial conRoto = new IndexadorMaterial(materialRepository, corpus, almacen, List.of(extractor), roto);

        MaterialResponse respuesta = conRoto.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        // El estudiante ve un mensaje claro; el detalle tecnico (la API key) queda solo en el log
        assertThat(respuesta.indexadoMotivo()).isEqualTo(IndexadorMaterial.MOTIVO_ERROR_AL_CARGAR).doesNotContain("OpenAI");
        assertThat(material.getIndexado()).isEqualTo(EstadoIndexado.ERROR);
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isZero();
        assertThat(almacen.ubicar("1/5/m1.txt")).isNotNull(); // el archivo sigue en el disco
    }

    @Test
    void unaFallaDeKimiMuestraUnMensajeClaroYNoElDetalleTecnico() throws IOException {
        archivo("m1", "txt");
        when(extractor.extraer(any(), any())).thenThrow(
            new ExtraccionTextoException("La API de Kimi respondio 400 al subir el archivo: text extract error: 文件解析失败"));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo())
            .isEqualTo("Ocurrió un error al intentar cargar tu material, intenta más tarde")
            .doesNotContain("Kimi").doesNotContain("400").doesNotContain("文件解析失败");
    }

    @Test
    void siUnReintentoFallaElMaterialQuedaEnErrorYSinSusFragmentosViejos() throws IOException {
        archivo("m1", "txt");
        indexador.agregarAlCorpus(USUARIO, "m1");
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo(1);
        when(extractor.extraer(any(), any())).thenThrow(new ExtraccionTextoException("Kimi no respondio"));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        // el estado dice la verdad: ERROR = no esta en el corpus
        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.cantidadFragmentos()).isNull();
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isZero();
    }

    @Test
    void unPdfEscaneadoSinTextoQuedaEnError() throws IOException {
        archivo("m1", "pdf");
        when(extractor.extraer(any(), any())).thenReturn("   \n  ");

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).contains("No se encontro texto");
    }

    @Test
    void siElArchivoYaNoEstaEnElDiscoQuedaEnError() throws IOException {
        archivo("m1", "txt");
        Files.delete(carpeta.resolve("1/5/m1.txt"));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).contains("ya no esta en el disco");
    }

    @Test
    void unaFallaInesperadaQuedaEnErrorSinTirarLaPeticion() throws IOException {
        archivo("m1", "txt");
        when(extractor.extraer(any(), any())).thenThrow(new IllegalStateException("boom"));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).isEqualTo(IndexadorMaterial.MOTIVO_ERROR_AL_CARGAR).doesNotContain("boom");
    }

    @Test
    void siElCorpusNoRespondeSeAvisaYElMaterialQuedaComoEstaba() throws IOException {
        Material material = archivo("m1", "txt");
        AlmacenVectorial caido = mock(AlmacenVectorial.class);
        when(caido.disponible()).thenReturn(false);
        IndexadorMaterial conCorpusCaido = new IndexadorMaterial(materialRepository, caido, almacen, List.of(extractor), embeddings);

        assertThatThrownBy(() -> conCorpusCaido.agregarAlCorpus(USUARIO, "m1")).isInstanceOf(CorpusNoDisponibleException.class);

        assertThat(material.getIndexado()).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        verify(extractor, never()).extraer(any(), any()); // ni siquiera se gasto la extraccion
    }

    @Test
    void siElCorpusSeCaeAlGuardarElMaterialVuelveAlEstadoAnterior() throws IOException {
        Material material = archivo("m1", "txt");
        AlmacenVectorial seCae = mock(AlmacenVectorial.class);
        when(seCae.disponible()).thenReturn(true);
        org.mockito.Mockito.doThrow(new CorpusNoDisponibleException("se cayo")).when(seCae).guardar(any());
        IndexadorMaterial conCorpusQueSeCae = new IndexadorMaterial(materialRepository, seCae, almacen, List.of(extractor), embeddings);

        assertThatThrownBy(() -> conCorpusQueSeCae.agregarAlCorpus(USUARIO, "m1")).isInstanceOf(CorpusNoDisponibleException.class);

        assertThat(material.getIndexado()).isEqualTo(EstadoIndexado.SIN_INDEXAR); // no quedo en INDEXANDO
    }

    // ---- quitar del corpus ----------------------------------------------------------------------------------

    @Test
    void quitarBorraLosFragmentosConservaElArchivoYDejaSinIndexar() throws IOException {
        Material material = archivo("m1", "txt");
        indexador.agregarAlCorpus(USUARIO, "m1");

        MaterialResponse respuesta = indexador.quitarDelCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("SIN_INDEXAR");
        assertThat(respuesta.cantidadFragmentos()).isNull();
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isZero();
        assertThat(material.getArchivo()).isNotNull();
        assertThat(almacen.ubicar("1/5/m1.txt")).isNotNull();
        verify(materialRepository, never()).delete(any(Material.class));
    }

    @Test
    void quitarSoloQuitaEseMaterial() throws IOException {
        archivo("m1", "txt");
        archivo("m2", "txt");
        indexador.agregarAlCorpus(USUARIO, "m1");
        indexador.agregarAlCorpus(USUARIO, "m2");

        indexador.quitarDelCorpus(USUARIO, "m1");

        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isZero();
        assertThat(corpus.contarDeMaterial(USUARIO, "m2")).isEqualTo(1);
    }

    @Test
    void quitarUnMaterialQueNoEstabaEnElCorpusNoFalla() throws IOException {
        archivo("m1", "txt");

        assertThat(indexador.quitarDelCorpus(USUARIO, "m1").indexado()).isEqualTo("SIN_INDEXAR");
    }

    @Test
    void quitarUnVideoDa409() {
        enlace("v1", TipoMaterial.VIDEO);

        assertThatThrownBy(() -> indexador.quitarDelCorpus(USUARIO, "v1")).isInstanceOf(MaterialNoIndexableException.class);
    }

    @Test
    void siElCorpusNoRespondeAlQuitarElEstadoNoCambia() throws IOException {
        Material material = archivo("m1", "txt");
        material.marcarIndexado(EstadoIndexado.EN_CORPUS, null, 3);
        AlmacenVectorial caido = mock(AlmacenVectorial.class);
        org.mockito.Mockito.doThrow(new CorpusNoDisponibleException("caido")).when(caido).borrarDeMaterial(any(), any());
        IndexadorMaterial conCorpusCaido = new IndexadorMaterial(materialRepository, caido, almacen, List.of(extractor), embeddings);

        assertThatThrownBy(() -> conCorpusCaido.quitarDelCorpus(USUARIO, "m1")).isInstanceOf(CorpusNoDisponibleException.class);

        assertThat(material.getIndexado()).isEqualTo(EstadoIndexado.EN_CORPUS);
    }

    // ---- aislamiento entre usuarios ----------------------------------------------------------------------

    @Test
    void lasBusquedasSoloVenElCorpusDelUsuarioQueAgrego() throws IOException {
        archivo("m1", "txt");
        indexador.agregarAlCorpus(USUARIO, "m1");

        float[] pregunta = embeddings.generar(List.of("derivada de una funcion")).get(0);

        assertThat(corpus.buscar(USUARIO, null, pregunta, embeddings.modelo(), 5, 0.3)).isNotEmpty();
        assertThat(corpus.buscar(OTRO_USUARIO, null, pregunta, embeddings.modelo(), 5, 0.3)).isEmpty();
    }

    // ---- aviso de paginas sin texto ---------------------------------------------------------------

    @Test
    void siElExtractorAvisaElMaterialQuedaEnElCorpusConElAviso() throws IOException {
        archivo("m1", "pdf");
        String aviso = "Solo se pudo leer el texto de 2 de 10 páginas: el resto parece ser imágenes";
        org.mockito.Mockito.doReturn(new TextoExtraido(TEXTO, aviso)).when(extractor).extraerConAviso(any(), any());

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        assertThat(respuesta.indexadoMotivo()).isEqualTo(aviso);
        assertThat(corpus.contarDeMaterial(USUARIO, "m1")).isEqualTo(1); // igual se agrega lo que si tenia texto
    }

    @Test
    void alAgregarDeNuevoUnArchivoYaSinAvisoElAvisoDesaparece() throws IOException {
        archivo("m1", "pdf");
        org.mockito.Mockito.doReturn(new TextoExtraido(TEXTO, "aviso viejo")).when(extractor).extraerConAviso(any(), any());
        indexador.agregarAlCorpus(USUARIO, "m1");
        org.mockito.Mockito.doCallRealMethod().when(extractor).extraerConAviso(any(), any());

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "m1");

        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        assertThat(respuesta.indexadoMotivo()).isNull();
    }
}
