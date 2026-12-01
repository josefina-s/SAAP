package com.saap.material.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.excepcion.UnidadNoEncontradaException;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.material.dto.MaterialResponse;
import com.saap.material.excepcion.ArchivoDemasiadoGrandeException;
import com.saap.material.excepcion.ArchivoNoPermitidoException;
import com.saap.material.excepcion.MaterialNoEncontradoException;
import com.saap.material.excepcion.SolicitudMaterialInvalidaException;
import com.saap.material.excepcion.UrlInvalidaException;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.Material;
import com.saap.material.model.TipoMaterial;
import com.saap.material.rag.AlmacenVectorial;
import com.saap.material.repository.MaterialRepository;
import com.saap.material.service.MaterialService.ArchivoParaServir;
import com.saap.material.service.MaterialService.SolicitudMaterial;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Tests de CU-08 (material de estudio): el repositorio de Mongo y el de materias estan simulados;
// el almacen de archivos es el real, sobre una carpeta temporal.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MaterialServiceTest {

    private static final Integer USUARIO = 1;
    private static final Integer MATERIA = 5;
    private static final Integer UNIDAD = 11;

    @Mock
    private MaterialRepository materialRepository;
    @Mock
    private MateriaRepository materiaRepository;
    @Mock
    private AlmacenVectorial almacenVectorial;

    @TempDir
    Path carpeta;

    private AlmacenArchivos almacen;
    private MaterialService servicio;
    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void preparar() {
        almacen = new AlmacenArchivos(carpeta.toString());
        servicio = new MaterialService(materialRepository, materiaRepository, almacenVectorial, almacen, reloj, 1); // maximo: 1 MB

        Materia materia = new Materia(USUARIO, "Programacion", null, (short) 3, "2026-2C");
        ReflectionTestUtils.setField(materia, "id", MATERIA);
        Unidad unidad = new Unidad("Recursividad", (short) 1);
        ReflectionTestUtils.setField(unidad, "id", UNIDAD);
        materia.agregarUnidad(unidad);
        when(materiaRepository.findByIdAndUsuarioId(MATERIA, USUARIO)).thenReturn(Optional.of(materia));
        when(materialRepository.save(any(Material.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ---- helpers ----------------------------------------------------------

    private SolicitudMaterial archivo(String titulo, String tags) {
        return new SolicitudMaterial(MATERIA, UNIDAD, "ARCHIVO", titulo, tags, null, null);
    }

    private SolicitudMaterial enlace(String tipo, String titulo, String url, Integer duracion) {
        return new SolicitudMaterial(MATERIA, null, tipo, titulo, null, url, duracion);
    }

    private MockMultipartFile pdf(String nombre, int bytes) {
        return new MockMultipartFile("archivo", nombre, "application/pdf", new byte[bytes]);
    }

    private long archivosEnDisco() throws IOException {
        try (Stream<Path> todos = Files.walk(carpeta)) {
            return todos.filter(Files::isRegularFile).count();
        }
    }

    private Material material(String id, String titulo, List<String> tags, Integer unidadId) {
        Material material = new Material(USUARIO, MATERIA, unidadId, TipoMaterial.ENLACE, titulo, LocalDateTime.of(2026, 10, 20, 12, 0), new ArrayList<>(tags));
        ReflectionTestUtils.setField(material, "id", id);
        return material;
    }

    // ---- alta de archivos ---------------------------------------------------------------

    @Test
    void unArchivoSeGuardaEnDiscoYSuMetadataEnMongo() throws IOException {
        MaterialResponse respuesta = servicio.crear(USUARIO, archivo("Apunte clase 4", "Recursividad, algoritmos, recursividad"), pdf("apunte_clase4.pdf", 2048));

        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        Material material = guardado.getValue();
        assertThat(material.getUsuarioId()).isEqualTo(USUARIO);
        assertThat(material.getMateriaId()).isEqualTo(MATERIA);
        assertThat(material.getUnidadId()).isEqualTo(UNIDAD);
        assertThat(material.getTipo()).isEqualTo(TipoMaterial.ARCHIVO);
        assertThat(material.getTitulo()).isEqualTo("Apunte clase 4");
        assertThat(material.getTags()).containsExactly("recursividad", "algoritmos"); // minusculas y sin repetidas
        assertThat(material.getFechaCarga()).isEqualTo(LocalDateTime.of(2026, 10, 26, 12, 0)); // UTC
        ArchivoMaterial datos = material.getArchivo();
        assertThat(datos.getNombreOriginal()).isEqualTo("apunte_clase4.pdf");
        assertThat(datos.getExtension()).isEqualTo("pdf");
        assertThat(datos.getMimeType()).isEqualTo("application/pdf");
        assertThat(datos.getTamanioKb()).isEqualTo(2);
        assertThat(datos.getRuta()).matches("1/5/[0-9a-f-]{36}\\.pdf");
        assertThat(Files.size(carpeta.resolve(datos.getRuta()))).isEqualTo(2048); // el archivo esta en disco
        assertThat(respuesta.archivo().seAbreEnNavegador()).isTrue();
        assertThat(respuesta.fechaCarga()).isEqualTo(LocalDateTime.of(2026, 10, 26, 9, 0)); // hora de Buenos Aires
    }

    @Test
    void sinTituloSeUsaElNombreDelArchivo() {
        MaterialResponse respuesta = servicio.crear(USUARIO, archivo("  ", null), pdf("Guia de ejercicios 3.pdf", 100));

        assertThat(respuesta.titulo()).isEqualTo("Guia de ejercicios 3");
    }

    @Test
    void laExtensionSeDeduceDelNombreYNoDeLoQueDeclareElNavegador() {
        // el navegador dice que es un PDF, pero es un ejecutable: se rechaza por la extension
        MockMultipartFile falso = new MockMultipartFile("archivo", "virus.exe", "application/pdf", new byte[10]);

        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("x", null), falso)).isInstanceOf(ArchivoNoPermitidoException.class);
    }

    @Test
    void seAdmitenLosTiposDelCasoDeUso() {
        for (String nombre : List.of("a.pdf", "a.docx", "a.doc", "a.pptx", "a.ppt", "a.xlsx", "a.xls", "a.png", "a.JPG", "a.jpeg", "a.gif", "a.webp")) {
            MaterialResponse respuesta = servicio.crear(USUARIO, archivo("t", null), new MockMultipartFile("archivo", nombre, null, new byte[10]));
            assertThat(respuesta.archivo().nombreOriginal()).isEqualTo(nombre);
        }
    }

    @Test
    void sePuedenRechazarTiposPeligrososOSinExtension() throws IOException {
        for (String nombre : List.of("pagina.html", "dibujo.svg", "script.js", "programa.exe", "sinextension", "archivo.")) {
            assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), new MockMultipartFile("archivo", nombre, null, new byte[10])))
                .as(nombre).isInstanceOf(ArchivoNoPermitidoException.class);
        }
        assertThat(archivosEnDisco()).isZero(); // nada se guardo
        verify(materialRepository, never()).save(any());
    }

    @Test
    void elMensajeDeUnTipoNoPermitidoListaLosAdmitidos() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), new MockMultipartFile("archivo", "a.exe", null, new byte[10])))
            .hasMessageContaining("No se admiten archivos .exe").hasMessageContaining("pdf").hasMessageContaining("xlsx");
    }

    @Test
    void unArchivoMasGrandeQueElMaximoSeRechazaInformandoElLimite() throws IOException {
        // E1
        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), pdf("grande.pdf", 1024 * 1024 + 1)))
            .isInstanceOf(ArchivoDemasiadoGrandeException.class).hasMessageContaining("1 MB");
        assertThat(archivosEnDisco()).isZero();
        verify(materialRepository, never()).save(any());
    }

    @Test
    void unArchivoDeExactamenteElMaximoSeAcepta() {
        assertThat(servicio.crear(USUARIO, archivo("t", null), pdf("justo.pdf", 1024 * 1024)).tipo()).isEqualTo("ARCHIVO");
    }

    @Test
    void sinArchivoOConArchivoVacioSeRechaza() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), null)).isInstanceOf(SolicitudMaterialInvalidaException.class);
        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), pdf("vacio.pdf", 0))).isInstanceOf(SolicitudMaterialInvalidaException.class);
    }

    @Test
    void elNombreDelArchivoSeLimpiaDeCarpetas() {
        MaterialResponse respuesta = servicio.crear(USUARIO, archivo("t", null), pdf("..\\..\\etc/passwd/../secreto.pdf", 100));

        assertThat(respuesta.archivo().nombreOriginal()).isEqualTo("secreto.pdf");
    }

    @Test
    void siFallaElGuardadoEnMongoElArchivoNoQuedaHuerfano() throws IOException {
        when(materialRepository.save(any(Material.class))).thenThrow(new IllegalStateException("Mongo caido"));

        assertThatThrownBy(() -> servicio.crear(USUARIO, archivo("t", null), pdf("a.pdf", 100))).isInstanceOf(IllegalStateException.class);
        assertThat(archivosEnDisco()).isZero();
    }

    // ---- alta de videos y enlaces -----------------------------------------------------------------

    @Test
    void unVideoGuardaLaUrlElDominioYLaDuracion() {
        MaterialResponse respuesta = servicio.crear(USUARIO, enlace("VIDEO", "Clase de recursividad", "https://www.youtube.com/watch?v=abc123", 45), null);

        assertThat(respuesta.tipo()).isEqualTo("VIDEO");
        assertThat(respuesta.archivo()).isNull();
        assertThat(respuesta.enlace().url()).isEqualTo("https://www.youtube.com/watch?v=abc123");
        assertThat(respuesta.enlace().dominio()).isEqualTo("youtube.com"); // sin el www.
        assertThat(respuesta.enlace().duracionMin()).isEqualTo(45);
    }

    @Test
    void unEnlaceNoGuardaDuracion() {
        MaterialResponse respuesta = servicio.crear(USUARIO, enlace("enlace", "Documentacion", "http://docs.ejemplo.org/guia", 30), null);

        assertThat(respuesta.tipo()).isEqualTo("ENLACE");
        assertThat(respuesta.enlace().duracionMin()).isNull();
    }

    @Test
    void lasUrlsInvalidasSeRechazanAntesDeGuardar() {
        // E2
        for (String url : new String[]{null, "", "   ", "no es una url", "www.sin-esquema.com", "ftp://servidor.com/a", "javascript:alert(1)",
            "https://", "http:///solo-ruta", "https://con espacio.com"}) {
            assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("ENLACE", "t", url, null), null))
                .as("url: " + url).isInstanceOf(UrlInvalidaException.class);
        }
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("ENLACE", "t", "https://ejemplo.com/" + "a".repeat(2000), null), null))
            .isInstanceOf(UrlInvalidaException.class);
        verify(materialRepository, never()).save(any());
    }

    @Test
    void unEnlaceNecesitaTitulo() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("ENLACE", " ", "https://ejemplo.com", null), null))
            .isInstanceOf(SolicitudMaterialInvalidaException.class).hasMessageContaining("titulo");
    }

    @Test
    void laDuracionDelVideoTieneQueSerRazonable() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("VIDEO", "t", "https://ejemplo.com", 0), null)).isInstanceOf(SolicitudMaterialInvalidaException.class);
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("VIDEO", "t", "https://ejemplo.com", 10_001), null)).isInstanceOf(SolicitudMaterialInvalidaException.class);
    }

    // ---- validaciones comunes -------------------------------------------------------------------

    @Test
    void laMateriaTieneQueSerDelUsuario() {
        when(materiaRepository.findByIdAndUsuarioId(MATERIA, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.crear(2, enlace("ENLACE", "t", "https://ejemplo.com", null), null)).isInstanceOf(MateriaNoEncontradaException.class);
        verify(materialRepository, never()).save(any());
    }

    @Test
    void laUnidadTieneQueSerDeEsaMateria() {
        SolicitudMaterial ajena = new SolicitudMaterial(MATERIA, 999, "ENLACE", "t", null, "https://ejemplo.com", null);

        assertThatThrownBy(() -> servicio.crear(USUARIO, ajena, null)).isInstanceOf(UnidadNoEncontradaException.class);
    }

    @Test
    void sinMateriaOConTipoDesconocidoSeRechaza() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, new SolicitudMaterial(null, null, "ENLACE", "t", null, "https://e.com", null), null))
            .isInstanceOf(SolicitudMaterialInvalidaException.class).hasMessageContaining("materia");
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("PODCAST", "t", "https://e.com", null), null))
            .isInstanceOf(SolicitudMaterialInvalidaException.class).hasMessageContaining("ARCHIVO, VIDEO o ENLACE");
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace(null, "t", "https://e.com", null), null)).isInstanceOf(SolicitudMaterialInvalidaException.class);
    }

    @Test
    void lasEtiquetasTienenLimites() {
        SolicitudMaterial muchas = new SolicitudMaterial(MATERIA, null, "ENLACE", "t", "a,b,c,d,e,f,g,h,i,j,k", "https://e.com", null);
        assertThatThrownBy(() -> servicio.crear(USUARIO, muchas, null)).isInstanceOf(SolicitudMaterialInvalidaException.class).hasMessageContaining("10 etiquetas");
        SolicitudMaterial larga = new SolicitudMaterial(MATERIA, null, "ENLACE", "t", "x".repeat(31), "https://e.com", null);
        assertThatThrownBy(() -> servicio.crear(USUARIO, larga, null)).isInstanceOf(SolicitudMaterialInvalidaException.class);
    }

    @Test
    void elTituloTieneUnLargoMaximo() {
        assertThatThrownBy(() -> servicio.crear(USUARIO, enlace("ENLACE", "t".repeat(201), "https://e.com", null), null))
            .isInstanceOf(SolicitudMaterialInvalidaException.class).hasMessageContaining("200");
    }

    // ---- busqueda ---------------------------------------------------------------------------------

    @Test
    void listarSinFiltrosDevuelveTodoElMaterialDelUsuario() {
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO))
            .thenReturn(List.of(material("a", "Apunte", List.of(), null), material("b", "Guia", List.of(), null)));

        assertThat(servicio.listar(USUARIO, null, null, null)).extracting(MaterialResponse::id).containsExactly("a", "b");
    }

    @Test
    void listarPorMateriaUsaElFiltroDeLaMateria() {
        when(materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(USUARIO, MATERIA))
            .thenReturn(List.of(material("a", "Apunte", List.of(), null)));

        assertThat(servicio.listar(USUARIO, MATERIA, null, "")).hasSize(1);
        verify(materialRepository, never()).findByUsuarioIdOrderByFechaCargaDesc(any());
    }

    @Test
    void laBusquedaIgnoraMayusculasYAcentos() {
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of(
            material("a", "Apunte de Recursión", List.of(), null), material("b", "Guía de ejercicios", List.of(), null)));

        assertThat(servicio.listar(USUARIO, null, null, "RECURSION")).extracting(MaterialResponse::id).containsExactly("a");
        assertThat(servicio.listar(USUARIO, null, null, "guia")).extracting(MaterialResponse::id).containsExactly("b");
        assertThat(servicio.listar(USUARIO, null, null, "  ejercicios ")).extracting(MaterialResponse::id).containsExactly("b");
        assertThat(servicio.listar(USUARIO, null, null, "inexistente")).isEmpty();
    }

    @Test
    void laBusquedaTambienMiraLasEtiquetasYElNombreDelArchivo() {
        Material conArchivo = material("c", "Sin relacion", List.of(), null);
        conArchivo.setArchivo(new ArchivoMaterial("Parcial 2025 resuelto.pdf", "pdf", "application/pdf", 10, "1/5/x.pdf"));
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of(
            material("a", "Apunte", List.of("algoritmos", "árboles"), null), conArchivo));

        assertThat(servicio.listar(USUARIO, null, null, "arboles")).extracting(MaterialResponse::id).containsExactly("a");
        assertThat(servicio.listar(USUARIO, null, null, "parcial 2025")).extracting(MaterialResponse::id).containsExactly("c");
    }

    @Test
    void sePuedeFiltrarPorUnidad() {
        when(materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(USUARIO, MATERIA)).thenReturn(List.of(
            material("a", "De la unidad", List.of(), UNIDAD), material("b", "De otra", List.of(), 12), material("c", "Sin unidad", List.of(), null)));

        assertThat(servicio.listar(USUARIO, MATERIA, UNIDAD, null)).extracting(MaterialResponse::id).containsExactly("a");
    }

    // ---- abrir y borrar ---------------------------------------------------------------------------------

    @Test
    void abrirUnArchivoDevuelveDondeEstaYComoEntregarlo() throws IOException {
        MaterialResponse creado = servicio.crear(USUARIO, archivo("t", null), pdf("apunte.pdf", 300));
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(guardado.getValue()));

        ArchivoParaServir servido = servicio.abrirArchivo(USUARIO, "m1");

        assertThat(servido.nombreOriginal()).isEqualTo("apunte.pdf");
        assertThat(servido.mimeType()).isEqualTo("application/pdf");
        assertThat(servido.seAbreEnNavegador()).isTrue();
        assertThat(Files.size(servido.ruta())).isEqualTo(300);
        assertThat(creado.id()).isNull(); // (el id lo pone Mongo al guardar de verdad)
    }

    @Test
    void unWordSeEntregaComoDescargaYNoSeAbreEnElNavegador() {
        servicio.crear(USUARIO, archivo("t", null), new MockMultipartFile("archivo", "informe.docx", null, new byte[50]));
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(guardado.getValue()));

        ArchivoParaServir servido = servicio.abrirArchivo(USUARIO, "m1");

        assertThat(servido.seAbreEnNavegador()).isFalse();
        assertThat(servido.mimeType()).contains("wordprocessingml");
    }

    @Test
    void elMaterialDeOtroUsuarioNoSeAbreNiSeBorra() {
        when(materialRepository.findByIdAndUsuarioId("m1", 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.abrirArchivo(2, "m1")).isInstanceOf(MaterialNoEncontradoException.class);
        assertThatThrownBy(() -> servicio.eliminar(2, "m1")).isInstanceOf(MaterialNoEncontradoException.class);
        verify(materialRepository, never()).delete(any());
    }

    @Test
    void unEnlaceNoTieneArchivoParaAbrir() {
        Material enlace = material("m1", "Un enlace", List.of(), null);
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(enlace));

        assertThatThrownBy(() -> servicio.abrirArchivo(USUARIO, "m1")).isInstanceOf(SolicitudMaterialInvalidaException.class);
    }

    @Test
    void siElArchivoYaNoEstaEnElDiscoSeInforma() throws IOException {
        servicio.crear(USUARIO, archivo("t", null), pdf("a.pdf", 100));
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(guardado.getValue()));
        Files.delete(carpeta.resolve(guardado.getValue().getArchivo().getRuta()));

        assertThatThrownBy(() -> servicio.abrirArchivo(USUARIO, "m1")).isInstanceOf(MaterialNoEncontradoException.class).hasMessageContaining("disco");
    }

    @Test
    void borrarUnMaterialBorraLaMetadataYElArchivo() throws IOException {
        servicio.crear(USUARIO, archivo("t", null), pdf("a.pdf", 100));
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        Material material = guardado.getValue();
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(material));
        assertThat(archivosEnDisco()).isEqualTo(1);

        servicio.eliminar(USUARIO, "m1");

        verify(materialRepository).delete(material);
        assertThat(archivosEnDisco()).isZero();
    }

    @Test
    void borrarUnaMateriaBorraTodoSuMaterial() throws IOException {
        servicio.crear(USUARIO, archivo("t", null), pdf("a.pdf", 100));
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        Material conArchivo = guardado.getValue();
        Material enlace = material("e", "Enlace", List.of(), null);
        when(materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(USUARIO, MATERIA)).thenReturn(List.of(conArchivo, enlace));

        servicio.eliminarDeMateria(USUARIO, MATERIA);

        verify(materialRepository).delete(conArchivo);
        verify(materialRepository).delete(enlace);
        assertThat(archivosEnDisco()).isZero();
    }

    @Test
    void borrarUnaUnidadBorraSoloElMaterialDeEsaUnidad() throws IOException {
        servicio.crear(USUARIO, archivo("De la unidad", null), pdf("a.pdf", 100)); // unidad 11
        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        Material conArchivo = guardado.getValue();
        when(materialRepository.findByUsuarioIdAndMateriaIdAndUnidadId(USUARIO, MATERIA, UNIDAD)).thenReturn(List.of(conArchivo));
        assertThat(archivosEnDisco()).isEqualTo(1);

        servicio.eliminarDeUnidad(USUARIO, MATERIA, UNIDAD);

        verify(materialRepository).delete(conArchivo);
        assertThat(archivosEnDisco()).isZero();
        verify(materialRepository, never()).findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(any(), any()); // no toca el resto de la materia
    }

    // ---- RAG: estado de indexado y fragmentos ----------------------------------------------------

    @Test
    void unArchivoNuevoSoloSeGuardaYQuedaSinIndexar() {
        MaterialResponse respuesta = servicio.crear(USUARIO, archivo("Apunte", null), pdf("a.pdf", 100));

        ArgumentCaptor<Material> guardado = ArgumentCaptor.forClass(Material.class);
        verify(materialRepository).save(guardado.capture());
        assertThat(guardado.getValue().getIndexado()).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        assertThat(respuesta.indexado()).isEqualTo("SIN_INDEXAR");
        assertThat(respuesta.indexable()).isTrue();
        assertThat(respuesta.indexableMotivo()).isNull();
        verifyNoInteractions(almacenVectorial); // subir no toca el corpus
        assertThat(respuesta.cantidadFragmentos()).isNull();
    }

    @Test
    void unEnlaceNoSeIndexa() {
        MaterialResponse respuesta = servicio.crear(USUARIO, enlace("ENLACE", "Docs", "https://docs.example.com", null), null);

        assertThat(respuesta.indexado()).isNull();
        assertThat(respuesta.indexable()).isFalse();
        assertThat(respuesta.indexableMotivo()).contains("videos y enlaces");
    }

    @Test
    void unVideoNoSePuedeAgregarAlCorpusYSeExplicaPorQue() {
        MaterialResponse respuesta = servicio.crear(USUARIO, enlace("VIDEO", "Clase", "https://youtu.be/x", 30), null);

        assertThat(respuesta.indexable()).isFalse();
        assertThat(respuesta.indexableMotivo()).contains("videos y enlaces");
    }

    @Test
    void unExcelNoSePuedeAgregarAlCorpusYSeExplicaPorQue() {
        MockMultipartFile excel = new MockMultipartFile("archivo", "notas.xlsx", "application/octet-stream", "x".getBytes());

        MaterialResponse respuesta = servicio.crear(USUARIO, archivo("Planilla", null), excel);

        assertThat(respuesta.indexado()).isEqualTo("SIN_INDEXAR");
        assertThat(respuesta.indexable()).isFalse();
        assertThat(respuesta.indexableMotivo()).contains(".xlsx").contains("PDF");
    }

    @Test
    void unMaterialAnteriorAlCorpusSinEstadoSeMuestraComoSinIndexar() {
        Material viejo = material("v1", "Viejo", List.of(), null);
        ReflectionTestUtils.setField(viejo, "tipo", TipoMaterial.ARCHIVO);
        viejo.setArchivo(new ArchivoMaterial("viejo.pdf", "pdf", "application/pdf", 10, "1/5/x.pdf"));
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of(viejo));

        assertThat(servicio.listar(USUARIO, null, null, null)).extracting(MaterialResponse::indexado).containsExactly("SIN_INDEXAR");
    }

    @Test
    void elEstadoDeIndexadoLlegaAlFrontendConSuMotivoYLaCantidadDeFragmentos() {
        Material listo = material("l1", "Listo", List.of(), null);
        ReflectionTestUtils.setField(listo, "tipo", TipoMaterial.ARCHIVO);
        listo.setArchivo(new ArchivoMaterial("listo.pdf", "pdf", "application/pdf", 10, "1/5/y.pdf"));
        listo.marcarIndexado(EstadoIndexado.EN_CORPUS, null, 12);
        Material fallido = material("f1", "Fallido", List.of(), null);
        ReflectionTestUtils.setField(fallido, "tipo", TipoMaterial.ARCHIVO);
        fallido.setArchivo(new ArchivoMaterial("f.pdf", "pdf", "application/pdf", 10, "1/5/z.pdf"));
        fallido.marcarIndexado(EstadoIndexado.ERROR, "No hay API key", null);
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of(listo, fallido));

        List<MaterialResponse> respuestas = servicio.listar(USUARIO, null, null, null);

        assertThat(respuestas.get(0).indexado()).isEqualTo("EN_CORPUS");
        assertThat(respuestas.get(0).cantidadFragmentos()).isEqualTo(12);
        assertThat(respuestas.get(1).indexado()).isEqualTo("ERROR");
        assertThat(respuestas.get(1).indexadoMotivo()).isEqualTo("No hay API key");
    }

    @Test
    void losEstadosViejosDeMongoSeLeenComoSinIndexar() {
        // materiales guardados antes del corpus: sus vectores todavia no estan en Qdrant
        assertThat(EstadoIndexado.desdeGuardado("LISTO")).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        assertThat(EstadoIndexado.desdeGuardado("PENDIENTE")).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        assertThat(EstadoIndexado.desdeGuardado("NO_SOPORTADO")).isEqualTo(EstadoIndexado.SIN_INDEXAR);
        assertThat(EstadoIndexado.desdeGuardado("EN_CORPUS")).isEqualTo(EstadoIndexado.EN_CORPUS);
        assertThat(EstadoIndexado.desdeGuardado(null)).isNull();
    }

    @Test
    void sePuedeSubirUnTxtOUnMarkdownParaElRag() {
        MockMultipartFile txt = new MockMultipartFile("archivo", "notas.txt", "text/plain", "hola".getBytes());
        MockMultipartFile md = new MockMultipartFile("archivo", "resumen.md", "text/markdown", "# hola".getBytes());

        assertThat(servicio.crear(USUARIO, archivo("Notas", null), txt).archivo().extension()).isEqualTo("txt");
        assertThat(servicio.crear(USUARIO, archivo("Resumen", null), md).archivo().extension()).isEqualTo("md");
    }

    @Test
    void borrarUnMaterialBorraTambienSusFragmentos() {
        Material m = material("m1", "t", List.of(), null);
        when(materialRepository.findByIdAndUsuarioId("m1", USUARIO)).thenReturn(Optional.of(m));

        servicio.eliminar(USUARIO, "m1");

        verify(almacenVectorial).borrarDeMaterial(USUARIO, "m1");
    }

    @Test
    void borrarUnaMateriaOUnaUnidadBorraLosFragmentosDeSuMaterial() {
        Material a = material("a", "A", List.of(), UNIDAD);
        Material b = material("b", "B", List.of(), null);
        when(materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(USUARIO, MATERIA)).thenReturn(List.of(a, b));
        when(materialRepository.findByUsuarioIdAndMateriaIdAndUnidadId(USUARIO, MATERIA, UNIDAD)).thenReturn(List.of(a));

        servicio.eliminarDeUnidad(USUARIO, MATERIA, UNIDAD);
        verify(almacenVectorial).borrarDeMaterial(USUARIO, "a");
        verify(almacenVectorial, never()).borrarDeMaterial(USUARIO, "b");

        servicio.eliminarDeMateria(USUARIO, MATERIA);
        verify(almacenVectorial).borrarDeMaterial(USUARIO, "b");
    }

    @Test
    void elMaterialDeOtroUsuarioNoBorraFragmentos() {
        when(materialRepository.findByIdAndUsuarioId("ajeno", USUARIO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.eliminar(USUARIO, "ajeno")).isInstanceOf(MaterialNoEncontradoException.class);
        verify(almacenVectorial, never()).borrarDeMaterial(any(), any());
    }
}
