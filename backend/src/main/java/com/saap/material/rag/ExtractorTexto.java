package com.saap.material.rag;

import java.nio.file.Path;

// RAG, paso 0 de la indexacion: sacar el texto de un archivo. Hay una implementacion por tipo de
// archivo y el IndexadorMaterial elige la que soporte la extension:
//   - ExtractorTextoLocal: .txt y .md, se leen en la propia maquina.
//   - ExtractorTextoDocumentos: .pdf, .doc(x) y .ppt(x), tambien en la propia maquina (PDFBox y Apache POI).
// Un archivo cuya extension no soporta ningun extractor queda como NO_SOPORTADO.
public interface ExtractorTexto {

    boolean soporta(String extension);

    // Devuelve el texto del archivo (puede ser vacio, por ejemplo en un PDF escaneado).
    // Lanza ExtraccionTextoException si no se pudo leer.
    String extraer(Path archivo, String nombreOriginal);
}
