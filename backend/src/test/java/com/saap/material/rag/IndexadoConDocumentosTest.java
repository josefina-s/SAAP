package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.saap.material.dto.MaterialResponse;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.Material;
import com.saap.material.model.TipoMaterial;
import com.saap.material.repository.MaterialRepository;
import com.saap.material.service.AlmacenArchivos;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

// Integracion del flujo "agregar a la biblioteca" con archivos de verdad: un PDF y un .docx generados
// aca mismo, el ExtractorTextoDocumentos REAL, el Fragmentador real, embeddings simulados y el almacen
// vectorial en memoria. Al final se hace una consulta (como el agente) y se verifica que recupera el
// fragmento del archivo correcto. Sin red ni APIs.
class IndexadoConDocumentosTest {

    private static final Integer USUARIO = 1;
    private static final Integer MATERIA = 5;

    @TempDir
    Path carpeta;

    private MaterialRepository materialRepository;
    private AlmacenVectorialEnMemoria corpus;
    private ProveedorEmbeddings embeddings;
    private IndexadorMaterial indexador;
    private RecuperadorFragmentos recuperador;

    @BeforeEach
    void preparar() {
        materialRepository = mock(MaterialRepository.class);
        corpus = new AlmacenVectorialEnMemoria();
        embeddings = new EmbeddingsSimulado();
        indexador = new IndexadorMaterial(materialRepository, corpus, new AlmacenArchivos(carpeta.toString()),
            List.of(new ExtractorTextoLocal(), new ExtractorTextoDocumentos()), embeddings);
        recuperador = new RecuperadorFragmentos(corpus, embeddings, new ConfiguracionRag());
        when(materialRepository.save(any(Material.class))).thenAnswer(i -> i.getArgument(0));
    }

    // Crea un material de tipo ARCHIVO ya subido (SIN_INDEXAR) cuyo archivo lo escribe `escritor`.
    private void subir(String id, String nombre, EscritorDeArchivo escritor) throws IOException {
        String extension = nombre.substring(nombre.lastIndexOf('.') + 1);
        String ruta = "1/5/" + id + "." + extension;
        Files.createDirectories(carpeta.resolve("1/5"));
        try (OutputStream out = Files.newOutputStream(carpeta.resolve(ruta))) {
            escritor.escribir(out);
        }
        Material material = new Material(USUARIO, MATERIA, null, TipoMaterial.ARCHIVO, "Material " + id,
            LocalDateTime.of(2026, 11, 1, 12, 0), new ArrayList<>());
        ReflectionTestUtils.setField(material, "id", id);
        material.setArchivo(new ArchivoMaterial(nombre, extension, "application/octet-stream", 1, ruta));
        material.marcarIndexado(EstadoIndexado.SIN_INDEXAR, null, null);
        when(materialRepository.findByIdAndUsuarioId(id, USUARIO)).thenReturn(Optional.of(material));
    }

    private void escribirPdf(OutputStream out, String texto) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDPage pagina = new PDPage();
            doc.addPage(pagina);
            try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText(texto);
                cs.endText();
            }
            doc.save(out);
        }
    }

    private void escribirDocx(OutputStream out) throws IOException {
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("Apunte de estadistica sobre la distribucion normal");
            XWPFTable tabla = doc.createTable(2, 2);
            tabla.getRow(0).getCell(0).setText("Desviacion");
            tabla.getRow(0).getCell(1).setText("Cobertura");
            tabla.getRow(1).getCell(0).setText("una sigma");
            tabla.getRow(1).getCell(1).setText("68 por ciento de los datos");
            doc.write(out);
        }
    }

    @Test
    void agregarUnPdfYUnDocxALaBibliotecaYConsultarloRecuperaElFragmentoCorrecto() throws IOException {
        subir("pdf1", "derivadas.pdf", out -> escribirPdf(out, "La derivada mide la tasa de cambio instantanea de una funcion"));
        subir("docx1", "estadistica.docx", this::escribirDocx);

        MaterialResponse delPdf = indexador.agregarAlCorpus(USUARIO, "pdf1");
        MaterialResponse delDocx = indexador.agregarAlCorpus(USUARIO, "docx1");

        assertThat(delPdf.indexado()).isEqualTo("EN_CORPUS");
        assertThat(delDocx.indexado()).isEqualTo("EN_CORPUS");
        assertThat(corpus.contarDeUsuario(USUARIO)).isGreaterThanOrEqualTo(2);

        List<FragmentoEncontrado> sobreDerivadas = recuperador.buscar(USUARIO, MATERIA, "tasa de cambio de una funcion derivada");
        assertThat(sobreDerivadas).isNotEmpty();
        assertThat(sobreDerivadas.get(0).materialId()).isEqualTo("pdf1");
        assertThat(sobreDerivadas.get(0).texto()).contains("derivada");

        // el contenido de la TABLA del docx tambien esta en el corpus
        List<FragmentoEncontrado> sobreSigma = recuperador.buscar(USUARIO, MATERIA, "cobertura de una sigma en la distribucion normal");
        assertThat(sobreSigma).isNotEmpty();
        assertThat(sobreSigma.get(0).materialId()).isEqualTo("docx1");
        assertThat(sobreSigma.get(0).texto()).contains("68 por ciento");
    }

    @Test
    void unDocxLargoSeFragmentaPorParrafosYNingunFragmentoTerminaAMitadDeOracion() throws IOException {
        // 40 parrafos de unos 180 caracteres: antes de separar los parrafos se cortaba a ciegas cada 800 caracteres
        subir("largo", "largo.docx", out -> {
            try (XWPFDocument doc = new XWPFDocument()) {
                for (int i = 1; i <= 40; i++) {
                    doc.createParagraph().createRun().setText("Parrafo " + i + ". La distribucion normal describe datos que se agrupan "
                        + "alrededor de la media. Su desvio estandar mide cuanto se alejan los datos del centro.");
                }
                doc.write(out);
            }
        });

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "largo");

        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        List<FragmentoEncontrado> fragmentos = corpus.buscar(USUARIO, null,
            embeddings.generar(List.of("distribucion normal desvio estandar")).get(0), embeddings.modelo(), 100, 0.0);
        assertThat(fragmentos.size()).isGreaterThan(5);
        // cada fragmento termina donde termina un parrafo
        assertThat(fragmentos).allSatisfy(f -> assertThat(f.texto()).endsWith("del centro."));
    }

    @Test
    void unPdfSinTextoQuedaEnErrorConElAvisoDelPdfEscaneadoYSinTocarElCorpus() throws IOException {
        subir("vacio", "escaneado.pdf", out -> {
            try (PDDocument doc = new PDDocument()) {
                doc.addPage(new PDPage());
                doc.save(out);
            }
        });

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "vacio");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).contains("No se encontro texto").contains("PDF escaneado");
        assertThat(corpus.contarDeUsuario(USUARIO)).isZero();
    }

    @Test
    void unArchivoRotoQuedaEnErrorConElMensajeAmableYElBackendSigueVivo() throws IOException {
        subir("roto", "roto.docx", out -> out.write("no soy un docx".getBytes()));

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "roto");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).isEqualTo(IndexadorMaterial.MOTIVO_ERROR_AL_CARGAR);
        assertThat(corpus.contarDeUsuario(USUARIO)).isZero();
    }

    @Test
    void unPdfConContrasenaMuestraAlEstudianteElMotivoRealPuesQuePuedeResolverlo() throws IOException {
        subir("clave", "protegido.pdf", out -> {
            try (PDDocument doc = new PDDocument()) {
                doc.addPage(new PDPage());
                var politica = new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy("duena", "lectora",
                    new org.apache.pdfbox.pdmodel.encryption.AccessPermission());
                politica.setEncryptionKeyLength(128);
                doc.protect(politica);
                doc.save(out);
            }
        });

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "clave");

        assertThat(respuesta.indexado()).isEqualTo("ERROR");
        assertThat(respuesta.indexadoMotivo()).contains("protegido con contraseña");
    }

    @FunctionalInterface
    private interface EscritorDeArchivo {
        void escribir(OutputStream out) throws IOException;
    }

    @Test
    void unPdfDeImagenesQuedaEnLaBibliotecaConElAvisoDeQueNoSePuedeLeer() throws IOException {
        // 10 paginas: solo la primera tiene texto; las demas son como una pagina que es una imagen
        subir("imagenes", "clase.pdf", out -> {
            try (PDDocument doc = new PDDocument()) {
                for (int i = 0; i < 10; i++) {
                    PDPage pagina = new PDPage();
                    doc.addPage(pagina);
                    if (i == 0) {
                        try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                            cs.beginText();
                            cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                            cs.newLineAtOffset(50, 700);
                            cs.showText("Esta pagina tiene bastante texto como para contar como leida");
                            cs.endText();
                        }
                    }
                }
                doc.save(out);
            }
        });

        MaterialResponse respuesta = indexador.agregarAlCorpus(USUARIO, "imagenes");

        assertThat(respuesta.indexado()).isEqualTo("EN_CORPUS");
        assertThat(respuesta.indexadoMotivo()).contains("Solo se pudo leer el texto de 1 de 10 páginas").contains("no hay OCR");
        assertThat(corpus.contarDeMaterial(USUARIO, "imagenes")).isPositive();
    }
}
