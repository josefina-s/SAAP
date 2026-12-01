package com.saap.material.rag;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.sl.usermodel.GroupShape;
import org.apache.poi.sl.usermodel.Shape;
import org.apache.poi.sl.usermodel.Slide;
import org.apache.poi.sl.usermodel.TableCell;
import org.apache.poi.sl.usermodel.TableShape;
import org.apache.poi.sl.usermodel.TextShape;
import org.apache.poi.util.IOUtils;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

// RAG, extraccion del texto de PDF, Word y PowerPoint EN LA PROPIA MAQUINA (sin llamar a ninguna API):
//   .pdf            -> Apache PDFBox
//   .docx / .pptx   -> Apache POI (poi-ooxml)
//   .doc  / .ppt    -> Apache POI (poi-scratchpad), los formatos binarios viejos de Office
// Hay un metodo por formato (leerPdf, leerDocx, leerPptx, leerDoc, leerPpt), cada uno de pocos pasos.
// Lo que no se lee: imagenes y graficos (un PDF escaneado es una imagen: no tiene texto y queda como
// "no se encontro texto"; hacer OCR queda fuera del alcance) y el orden visual exacto de las formulas.
//
// El texto sale con UNA LINEA EN BLANCO ENTRE PARRAFOS (cada parrafo de un Word, cada cuadro de texto o tabla de
// una diapositiva, cada parrafo que detecta PDFBox en un PDF). El Fragmentador corta justamente por esas lineas en
// blanco, asi que sin ellas un archivo entero seria un unico bloque y se cortaria a ciegas cada 800 caracteres.
//
// Cuidados:
//   - Limpieza: el texto pasa por LimpiadorDeTexto, que saca los diagramas dibujados con caracteres (bordes, cajas, flechas).
//   - Topes: un PDF no puede pasar de MAX_PAGINAS y el texto extraido no puede pasar de MAX_CARACTERES
//     (si lo pasa, se rechaza con un mensaje claro en vez de cortar el texto en silencio).
//   - Zips "bomba": un .docx/.pptx es un zip y uno malicioso puede descomprimirse a gigabytes. POI lo
//     controla con ZipSecureFile; aca se dejan los limites puestos a proposito (ver el bloque static).
//   - Un archivo roto, vacio o con un formato distinto al de su extension lanza ExtraccionTextoException
//     y el material queda en ERROR: nunca se cae el backend.
@Component
public class ExtractorTextoDocumentos implements ExtractorTexto {

    private static final Logger log = LoggerFactory.getLogger(ExtractorTextoDocumentos.class);

    static final int MAX_PAGINAS_PDF = 500;
    static final int MAX_CARACTERES = 2_000_000;

    private static final Set<String> EXTENSIONES = Set.of("pdf", "docx", "pptx", "doc", "ppt");

    static {
        // Limites de seguridad de POI (son globales de la JVM; solo los usa esta clase):
        ZipSecureFile.setMinInflateRatio(0.01);          // un zip que se descomprime mas de 100 veces es sospechoso
        ZipSecureFile.setMaxEntrySize(100L * 1024 * 1024); // ninguna parte del .docx/.pptx puede pesar mas de 100 MB descomprimida
        ZipSecureFile.setMaxTextSize(MAX_CARACTERES);    // ni tener mas texto que el tope de arriba
        IOUtils.setByteArrayMaxOverride(100 * 1024 * 1024); // POI no reserva mas de 100 MB por registro (.doc/.ppt)
    }

    private final int maxPaginasPdf;
    private final int maxCaracteres;

    @Autowired
    public ExtractorTextoDocumentos() {
        this(MAX_PAGINAS_PDF, MAX_CARACTERES);
    }

    // Para los tests: permite probar los topes con archivos chicos.
    ExtractorTextoDocumentos(int maxPaginasPdf, int maxCaracteres) {
        this.maxPaginasPdf = maxPaginasPdf;
        this.maxCaracteres = maxCaracteres;
    }

    @Override
    public boolean soporta(String extension) {
        return EXTENSIONES.contains(extension);
    }

    @Override
    public String extraer(Path archivo, String nombreOriginal) {
        String extension = extensionDe(nombreOriginal);
        try {
            String leido = switch (extension) {
                case "pdf" -> leerPdf(archivo);
                case "docx" -> leerDocx(archivo);
                case "pptx" -> leerPptx(archivo);
                case "doc" -> leerDoc(archivo);
                case "ppt" -> leerPpt(archivo);
                default -> throw new ExtraccionTextoException("Formato no soportado: ." + extension);
            };
            // Se sacan los diagramas dibujados con caracteres ("+-----+", "|  CAJA  |", "──>") antes de fragmentar
            String texto = LimpiadorDeTexto.limpiar(leido);
            if (texto.length() > maxCaracteres) {
                throw new ArchivoNoProcesableException(
                    "El archivo tiene demasiado texto para agregarlo a la biblioteca. Probá con una parte del documento");
            }
            return texto;
        } catch (ExtraccionTextoException ex) {
            throw ex; // ya viene con su mensaje (y los de ArchivoNoProcesable se le muestran al estudiante)
        } catch (IOException | RuntimeException | LinkageError ex) {
            // Archivo roto, vacio, o con un formato que no es el de su extension. El detalle va al log.
            log.warn("No se pudo leer el archivo {}: {}", nombreOriginal, ex.toString());
            throw new ExtraccionTextoException("No se pudo leer el archivo " + nombreOriginal, ex);
        }
    }

    // ---- Un metodo por formato ----------------------------------------------------------------

    // PDF: se abre, se verifica el tope de paginas y PDFBox devuelve el texto de todas.
    String leerPdf(Path archivo) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(archivo.toFile())) {
            if (pdf.getNumberOfPages() > maxPaginasPdf) {
                throw new ArchivoNoProcesableException("El PDF tiene demasiadas páginas (más de " + maxPaginasPdf
                    + ") para agregarlo a la biblioteca. Probá con una parte del documento");
            }
            PDFTextStripper lector = new PDFTextStripper();
            // PDFBox detecta los parrafos (por sangria y separacion entre lineas) y con esto marca el final de cada uno
            // con una linea en blanco. Sin esto devuelve solo saltos de linea simples y todo el PDF seria un bloque.
            lector.setParagraphEnd("\n\n");
            return lector.getText(pdf);
        } catch (InvalidPasswordException ex) {
            throw new ArchivoNoProcesableException("El PDF está protegido con contraseña: sacale la protección y volvé a subirlo", ex);
        }
    }

    // .docx: se recorren los elementos del cuerpo EN ORDEN; cada parrafo es un bloque y cada tabla es otro (una linea por fila).
    String leerDocx(Path archivo) throws IOException {
        try (InputStream in = Files.newInputStream(archivo); XWPFDocument docx = new XWPFDocument(in)) {
            StringBuilder texto = new StringBuilder();
            for (IBodyElement elemento : docx.getBodyElements()) {
                if (elemento instanceof XWPFParagraph parrafo) {
                    agregarBloque(texto, parrafo.getText());
                } else if (elemento instanceof XWPFTable tabla) {
                    List<String> filas = new ArrayList<>();
                    for (XWPFTableRow fila : tabla.getRows()) {
                        filas.add(String.join(" | ", fila.getTableCells().stream().map(XWPFTableCell::getText).toList()));
                    }
                    agregarBloque(texto, String.join("\n", filas));
                }
                controlarTope(texto);
            }
            return texto.toString();
        }
    }

    // .pptx: el texto de cada diapositiva (cuadros de texto y tablas), con un rotulo "Diapositiva N" pegado al principio.
    String leerPptx(Path archivo) throws IOException {
        try (InputStream in = Files.newInputStream(archivo); XMLSlideShow pptx = new XMLSlideShow(in)) {
            return textoDeDiapositivas(pptx.getSlides());
        }
    }

    // .doc (Word viejo): POI ya trae un extractor que devuelve el texto de cada parrafo; se separan con una linea en blanco.
    String leerDoc(Path archivo) throws IOException {
        try (InputStream in = Files.newInputStream(archivo); HWPFDocument doc = new HWPFDocument(in);
             WordExtractor extractor = new WordExtractor(doc)) {
            StringBuilder texto = new StringBuilder();
            for (String parrafo : extractor.getParagraphText()) {
                agregarBloque(texto, parrafo);
            }
            return texto.toString();
        }
    }

    // .ppt (PowerPoint viejo): igual que el .pptx, con la clase de POI para el formato viejo.
    String leerPpt(Path archivo) throws IOException {
        try (InputStream in = Files.newInputStream(archivo); HSLFSlideShow ppt = new HSLFSlideShow(in)) {
            return textoDeDiapositivas(ppt.getSlides());
        }
    }

    // ---- Ayudas -----------------------------------------------------------------------------------

    // Comun a .pptx y .ppt (las dos clases de POI comparten la interfaz Slide).
    private String textoDeDiapositivas(List<? extends Slide<?, ?>> diapositivas) {
        StringBuilder texto = new StringBuilder();
        int numero = 1;
        for (Slide<?, ?> diapositiva : diapositivas) {
            // el rotulo va pegado al texto de su diapositiva (sin linea en blanco), para que nunca quede solo al final de un fragmento
            texto.append("Diapositiva ").append(numero++).append('\n');
            agregarFormas(texto, diapositiva.getShapes());
            controlarTope(texto);
        }
        return texto.toString();
    }

    // Una forma puede ser un cuadro de texto, una tabla o un grupo de formas (se entra en el grupo).
    private void agregarFormas(StringBuilder texto, List<? extends Shape<?, ?>> formas) {
        for (Shape<?, ?> forma : formas) {
            if (forma instanceof TableShape<?, ?> tabla) {
                StringBuilder filas = new StringBuilder();
                for (int fila = 0; fila < tabla.getNumberOfRows(); fila++) {
                    StringBuilder linea = new StringBuilder();
                    for (int columna = 0; columna < tabla.getNumberOfColumns(); columna++) {
                        TableCell<?, ?> celda = tabla.getCell(fila, columna);
                        if (columna > 0) {
                            linea.append(" | ");
                        }
                        linea.append(celda == null ? "" : celda.getText());
                    }
                    filas.append(linea).append('\n');
                }
                agregarBloque(texto, filas.toString()); // la tabla entera es un bloque
            } else if (forma instanceof TextShape<?, ?> cuadro) {
                agregarBloque(texto, cuadro.getText());
            } else if (forma instanceof GroupShape<?, ?> grupo) {
                agregarFormas(texto, grupo.getShapes());
            }
        }
    }

    // Agrega un bloque de texto (un parrafo, un cuadro de texto, una tabla) y deja una linea en blanco despues.
    private static void agregarBloque(StringBuilder texto, String bloque) {
        if (bloque != null && !bloque.isBlank()) {
            texto.append(bloque.strip()).append("\n\n");
        }
    }

    // Corta apenas el texto pasa el tope, sin seguir leyendo un archivo gigante.
    private void controlarTope(StringBuilder texto) {
        if (texto.length() > maxCaracteres) {
            throw new ArchivoNoProcesableException(
                "El archivo tiene demasiado texto para agregarlo a la biblioteca. Probá con una parte del documento");
        }
    }

    private static String extensionDe(String nombre) {
        int punto = nombre == null ? -1 : nombre.lastIndexOf('.');
        return punto < 0 ? "" : nombre.substring(punto + 1).toLowerCase();
    }
}
