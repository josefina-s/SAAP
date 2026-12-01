package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.poi.hslf.usermodel.HSLFSlide;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTextBox;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextBox;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// Extraccion local de PDF, Word y PowerPoint. Los archivos se generan en cada test con las mismas
// librerias (PDFBox y POI), asi que el texto esperado es conocido. Sin red.
class ExtractorTextoDocumentosTest {

    @TempDir
    Path carpeta;

    private final ExtractorTextoDocumentos extractor = new ExtractorTextoDocumentos();

    // ---- Archivos de prueba ---------------------------------------------------------------------

    private Path pdf(String nombre, String... paginas) throws IOException {
        Path ruta = carpeta.resolve(nombre);
        try (PDDocument doc = new PDDocument()) {
            for (String texto : paginas) {
                PDPage pagina = new PDPage();
                doc.addPage(pagina);
                if (!texto.isEmpty()) {
                    try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                        cs.beginText();
                        cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        cs.newLineAtOffset(50, 700);
                        cs.showText(texto);
                        cs.endText();
                    }
                }
            }
            doc.save(ruta.toFile());
        }
        return ruta;
    }

    private Path docx() throws IOException {
        Path ruta = carpeta.resolve("apunte.docx");
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(ruta)) {
            doc.createParagraph().createRun().setText("Teorema de Bayes");
            XWPFTable tabla = doc.createTable(2, 2);
            tabla.getRow(0).getCell(0).setText("Evento");
            tabla.getRow(0).getCell(1).setText("Probabilidad");
            tabla.getRow(1).getCell(0).setText("Lluvia");
            tabla.getRow(1).getCell(1).setText("0,3");
            doc.createParagraph().createRun().setText("Fin del apunte");
            doc.write(out);
        }
        return ruta;
    }

    private Path pptx() throws IOException {
        Path ruta = carpeta.resolve("clase.pptx");
        try (XMLSlideShow ppt = new XMLSlideShow(); OutputStream out = Files.newOutputStream(ruta)) {
            XSLFSlide uno = ppt.createSlide();
            XSLFTextBox cuadro = uno.createTextBox();
            cuadro.setText("Arboles binarios de busqueda");
            XSLFSlide dos = ppt.createSlide();
            XSLFTable tabla = dos.createTable(1, 2);
            tabla.getCell(0, 0).setText("Operacion");
            tabla.getCell(0, 1).setText("Costo O(log n)");
            ppt.write(out);
        }
        return ruta;
    }

    private Path ppt() throws IOException {
        Path ruta = carpeta.resolve("viejo.ppt");
        try (HSLFSlideShow ppt = new HSLFSlideShow(); OutputStream out = Files.newOutputStream(ruta)) {
            HSLFSlide diapositiva = ppt.createSlide();
            HSLFTextBox cuadro = new HSLFTextBox();
            cuadro.setText("Grafos y recorridos");
            diapositiva.addShape(cuadro);
            ppt.write(out);
        }
        return ruta;
    }

    private Path archivoConBytes(String nombre, byte[] bytes) throws IOException {
        Path ruta = carpeta.resolve(nombre);
        Files.write(ruta, bytes);
        return ruta;
    }

    // ---- Formatos soportados ------------------------------------------------------------------

    @Test
    void soportaLosFormatosDeDocumentosYNoLosDeTexto() {
        for (String ext : new String[] {"pdf", "docx", "pptx", "doc", "ppt"}) {
            assertThat(extractor.soporta(ext)).as(ext).isTrue();
        }
        for (String ext : new String[] {"txt", "md", "xlsx", "png", "mp4", ""}) {
            assertThat(extractor.soporta(ext)).as(ext).isFalse();
        }
    }

    @Test
    void extraeElTextoDeUnPdfDeVariasPaginas() throws IOException {
        Path ruta = pdf("apunte.pdf", "La derivada mide el cambio instantaneo", "La integral acumula area");

        String texto = extractor.extraer(ruta, "apunte.pdf");

        assertThat(texto).contains("La derivada mide el cambio instantaneo").contains("La integral acumula area");
    }

    @Test
    void extraeParrafosYTablasDeUnDocxEnOrden() throws IOException {
        String texto = extractor.extraer(docx(), "apunte.docx");

        assertThat(texto).contains("Teorema de Bayes").contains("Evento | Probabilidad").contains("Lluvia | 0,3").contains("Fin del apunte");
        // el orden del documento se respeta: titulo, tabla, cierre
        assertThat(texto.indexOf("Teorema de Bayes")).isLessThan(texto.indexOf("Lluvia"));
        assertThat(texto.indexOf("Lluvia")).isLessThan(texto.indexOf("Fin del apunte"));
    }

    @Test
    void extraeElTextoDeCadaDiapositivaDeUnPptxIncluidasLasTablas() throws IOException {
        String texto = extractor.extraer(pptx(), "clase.pptx");

        assertThat(texto).contains("Diapositiva 1").contains("Arboles binarios de busqueda")
            .contains("Diapositiva 2").contains("Operacion | Costo O(log n)");
    }

    @Test
    void extraeElTextoDeUnPptViejo() throws IOException {
        String texto = extractor.extraer(ppt(), "viejo.ppt");

        assertThat(texto).contains("Diapositiva 1").contains("Grafos y recorridos");
    }

    // ---- Parrafos: el texto sale con una linea en blanco entre bloques (el Fragmentador corta por ellas) ----

    private static java.util.List<String> bloques(String texto) {
        return java.util.Arrays.stream(texto.split("\\n\\s*\\n")).map(String::strip).filter(b -> !b.isEmpty()).toList();
    }

    @Test
    void cadaParrafoYCadaTablaDeUnDocxEsUnBloque() throws IOException {
        java.util.List<String> bloques = bloques(extractor.extraer(docx(), "apunte.docx"));

        assertThat(bloques).containsExactly("Teorema de Bayes", "Evento | Probabilidad\nLluvia | 0,3", "Fin del apunte");
    }

    @Test
    void cadaCuadroDeTextoDeUnPptxEsUnBloqueYElRotuloDeLaDiapositivaVaConSuTexto() throws IOException {
        java.util.List<String> bloques = bloques(extractor.extraer(pptx(), "clase.pptx"));

        assertThat(bloques).containsExactly("Diapositiva 1\nArboles binarios de busqueda", "Diapositiva 2\nOperacion | Costo O(log n)");
    }

    @Test
    void lasLineasSeparadasEnUnPdfSeDetectanComoParrafosDistintos() throws IOException {
        Path ruta = carpeta.resolve("dos-parrafos.pdf");
        try (PDDocument doc = new PDDocument()) {
            PDPage pagina = new PDPage();
            doc.addPage(pagina);
            try (PDPageContentStream cs = new PDPageContentStream(doc, pagina)) {
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.beginText();
                cs.newLineAtOffset(50, 700);
                cs.showText("Primer parrafo del apunte.");
                cs.endText();
                cs.beginText();
                cs.newLineAtOffset(50, 600); // mucha separacion vertical: otro parrafo
                cs.showText("Segundo parrafo del apunte.");
                cs.endText();
            }
            doc.save(ruta.toFile());
        }

        assertThat(bloques(extractor.extraer(ruta, "dos-parrafos.pdf"))).containsExactly("Primer parrafo del apunte.", "Segundo parrafo del apunte.");
    }

    @Test
    void losDiagramasDibujadosConCaracteresSeLimpianYQuedaElTexto() throws IOException {
        Path ruta = carpeta.resolve("diagrama.docx");
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(ruta)) {
            doc.createParagraph().createRun().setText("Tecnologia RAID");
            for (String linea : new String[] {"+-------------------------+", "|     TECNOLOGIA RAID     |", "+------------+------------+",
                "v            v", "[ RAID 0 ]    [ RAID 1 ]", "[1. Identificar] ──> [2. Preservar]"}) {
                doc.createParagraph().createRun().setText(linea);
            }
            doc.createParagraph().createRun().setText("El RAID 1 duplica la informacion.");
            doc.write(out);
        }

        String texto = extractor.extraer(ruta, "diagrama.docx");

        assertThat(texto).doesNotContain("+---").doesNotContain("──").doesNotContain("|");
        assertThat(texto).contains("TECNOLOGIA RAID").contains("[ RAID 0 ] [ RAID 1 ]").contains("[1. Identificar] → [2. Preservar]")
            .contains("El RAID 1 duplica la informacion.");
    }

    @Test
    void laExtensionSeLeeDelNombreOriginalSinImportarMayusculas() throws IOException {
        Path ruta = pdf("guardado-con-otro-nombre.bin", "Texto de prueba");

        assertThat(extractor.extraer(ruta, "Apunte.PDF")).contains("Texto de prueba");
    }

    // ---- Archivos problematicos ---------------------------------------------------------------

    @Test
    void unPdfSinTextoDevuelveVacioParaQueElIndexadorAvise() throws IOException {
        Path ruta = pdf("escaneado.pdf", "", "");

        assertThat(extractor.extraer(ruta, "escaneado.pdf").isBlank()).isTrue();
    }

    @Test
    void unDocxSinTextoDevuelveVacio() throws IOException {
        Path ruta = carpeta.resolve("vacio.docx");
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(ruta)) {
            doc.write(out);
        }

        assertThat(extractor.extraer(ruta, "vacio.docx").isBlank()).isTrue();
    }

    @Test
    void unArchivoCorruptoLanzaExtraccionTextoException() throws IOException {
        byte[] basura = "esto no es un archivo de office ni un pdf".getBytes(StandardCharsets.UTF_8);
        for (String nombre : new String[] {"roto.pdf", "roto.docx", "roto.pptx", "roto.doc", "roto.ppt"}) {
            Path ruta = archivoConBytes(nombre, basura);
            assertThatThrownBy(() -> extractor.extraer(ruta, nombre)).as(nombre)
                .isInstanceOf(ExtraccionTextoException.class).hasMessageContaining("No se pudo leer el archivo " + nombre);
        }
    }

    @Test
    void unArchivoVacioLanzaExtraccionTextoException() throws IOException {
        for (String nombre : new String[] {"cero.pdf", "cero.docx", "cero.pptx", "cero.doc", "cero.ppt"}) {
            Path ruta = archivoConBytes(nombre, new byte[0]);
            assertThatThrownBy(() -> extractor.extraer(ruta, nombre)).as(nombre).isInstanceOf(ExtraccionTextoException.class);
        }
    }

    @Test
    void unArchivoQueNoExisteLanzaExtraccionTextoException() {
        Path inexistente = carpeta.resolve("no-existe.pdf");

        assertThatThrownBy(() -> extractor.extraer(inexistente, "no-existe.pdf")).isInstanceOf(ExtraccionTextoException.class);
    }

    @Test
    void unDocxConExtensionDePdfLanzaExtraccionTextoException() throws IOException {
        Path ruta = docx();

        assertThatThrownBy(() -> extractor.extraer(ruta, "engañado.pdf")).isInstanceOf(ExtraccionTextoException.class);
    }

    @Test
    void unaExtensionNoSoportadaLanzaExtraccionTextoException() throws IOException {
        Path ruta = archivoConBytes("datos.xlsx", new byte[] {1, 2, 3});

        assertThatThrownBy(() -> extractor.extraer(ruta, "datos.xlsx"))
            .isInstanceOf(ExtraccionTextoException.class).hasMessageContaining("Formato no soportado");
    }

    @Test
    void unPdfConContrasenaDaUnMensajeParaLaEstudiante() throws IOException {
        Path ruta = carpeta.resolve("protegido.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            StandardProtectionPolicy politica = new StandardProtectionPolicy("duena", "lectora", new AccessPermission());
            politica.setEncryptionKeyLength(128);
            doc.protect(politica);
            doc.save(ruta.toFile());
        }

        assertThatThrownBy(() -> extractor.extraer(ruta, "protegido.pdf"))
            .isInstanceOf(ArchivoNoProcesableException.class).hasMessageContaining("protegido con contraseña");
    }

    // ---- Topes -------------------------------------------------------------------------------

    @Test
    void unPdfConMasPaginasQueElTopeSeRechazaConUnMensajeClaro() throws IOException {
        ExtractorTextoDocumentos conTope = new ExtractorTextoDocumentos(2, 1_000_000);
        Path ruta = pdf("largo.pdf", "uno", "dos", "tres");

        assertThatThrownBy(() -> conTope.extraer(ruta, "largo.pdf"))
            .isInstanceOf(ArchivoNoProcesableException.class).hasMessageContaining("demasiadas páginas");
    }

    @Test
    void unTextoMasLargoQueElTopeSeRechazaEnVezDeCortarseEnSilencio() throws IOException {
        ExtractorTextoDocumentos conTope = new ExtractorTextoDocumentos(500, 20);
        Path ruta = pdf("texto.pdf", "Este texto es mas largo que veinte caracteres");

        assertThatThrownBy(() -> conTope.extraer(ruta, "texto.pdf"))
            .isInstanceOf(ArchivoNoProcesableException.class).hasMessageContaining("demasiado texto");
    }

    @Test
    void elTopeDeTextoTambienCortaLosDocxYLosPptx() throws IOException {
        ExtractorTextoDocumentos conTope = new ExtractorTextoDocumentos(500, 10);
        Path word = docx();
        Path slides = pptx();

        assertThatThrownBy(() -> conTope.extraer(word, "apunte.docx")).isInstanceOf(ArchivoNoProcesableException.class);
        assertThatThrownBy(() -> conTope.extraer(slides, "clase.pptx")).isInstanceOf(ArchivoNoProcesableException.class);
    }

    // ---- Aviso de paginas sin texto (PDF y PowerPoint que son imagenes) ------------------------------------

    private static final String PAGINA_CON_TEXTO = "Esta pagina tiene bastante texto como para contar como leida";

    // Un PDF con `conTexto` paginas con texto seguidas de `sinTexto` paginas en blanco (como una pagina que es una imagen).
    private Path pdfConPaginas(int conTexto, int sinTexto) throws IOException {
        String[] paginas = new String[conTexto + sinTexto];
        for (int i = 0; i < paginas.length; i++) {
            paginas[i] = i < conTexto ? PAGINA_CON_TEXTO : "";
        }
        return pdf("paginas.pdf", paginas);
    }

    @Test
    void unPdfQueEsCasiTodoImagenAvisaCuantasPaginasSePudieronLeer() throws IOException {
        TextoExtraido resultado = extractor.extraerConAviso(pdfConPaginas(2, 8), "clase.pdf");

        assertThat(resultado.aviso()).contains("Solo se pudo leer el texto de 2 de 10 páginas").contains("no hay OCR");
        assertThat(resultado.texto()).contains(PAGINA_CON_TEXTO); // el texto que si habia se conserva
    }

    @Test
    void unPdfSinNingunaPaginaConTextoAvisaQueNoSePudoLeerNinguna() throws IOException {
        TextoExtraido resultado = extractor.extraerConAviso(pdfConPaginas(0, 6), "escaneado.pdf");

        assertThat(resultado.aviso()).contains("ninguna de las 6 páginas").contains("versión del archivo que tenga texto");
    }

    @Test
    void unPdfConTextoEnTodasLasPaginasNoAvisa() throws IOException {
        assertThat(extractor.extraerConAviso(pdfConPaginas(10, 0), "apunte.pdf").aviso()).isNull();
    }

    @Test
    void unPdfConMenosDeLaMitadDePaginasSinTextoNoAvisa() throws IOException {
        // 4 de 10 (40%): caso normal, por ejemplo una portada, una pagina de imagen y varias de titulo
        assertThat(extractor.extraerConAviso(pdfConPaginas(6, 4), "apunte.pdf").aviso()).isNull();
    }

    @Test
    void unPdfMuyCortoNoAvisaAunqueNoTengaTexto() throws IOException {
        // con menos de 5 paginas no hay base para decir que "casi todo" es imagen
        assertThat(extractor.extraerConAviso(pdfConPaginas(0, 3), "corto.pdf").aviso()).isNull();
    }

    @Test
    void elAvisoNoCambiaElTextoQueDevuelveExtraer() throws IOException {
        Path ruta = pdfConPaginas(3, 7);

        assertThat(extractor.extraerConAviso(ruta, "clase.pdf").texto()).isEqualTo(extractor.extraer(ruta, "clase.pdf"));
    }

    @Test
    void unaPresentacionCasiSinTextoAvisaPorDiapositivas() throws IOException {
        Path ruta = carpeta.resolve("imagenes.pptx");
        try (XMLSlideShow ppt = new XMLSlideShow(); OutputStream out = Files.newOutputStream(ruta)) {
            ppt.createSlide().createTextBox().setText(PAGINA_CON_TEXTO);
            for (int i = 0; i < 5; i++) {
                ppt.createSlide(); // una diapositiva sin texto (en la practica, solo una imagen)
            }
            ppt.write(out);
        }

        assertThat(extractor.extraerConAviso(ruta, "imagenes.pptx").aviso())
            .contains("Solo se pudo leer el texto de 1 de 6 diapositivas").contains("no hay OCR");
    }

    @Test
    void unDocxNuncaAvisaDePaginasSinTexto() throws IOException {
        assertThat(extractor.extraerConAviso(docx(), "apunte.docx").aviso()).isNull();
    }
}
