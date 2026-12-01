package com.saap.material.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Paso 1 del experimento de chunks: vuelca a un JSON el texto de cada archivo del examen, leido con los extractores
// REALES del backend (sin y con LimpiadorDeTexto) y los fragmentos que produce el Fragmentador REAL con sus valores
// actuales (800 / 100). El script de Python usa los textos para probar otras configuraciones y los fragmentos para
// comprobar que su copia del fragmentador da exactamente lo mismo que el de Java.
//
// Uso (lo ejecuta ejecutar.py solo):  java VolcarTextos <salida.json> <id=archivo> [<id=archivo> ...]
// Esta en el paquete com.saap.material.rag porque usa metodos que no son publicos.
public class VolcarTextos {

    public static void main(String[] args) throws Exception {
        ExtractorTextoDocumentos extractor = new ExtractorTextoDocumentos();
        Map<String, Object> salida = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            String id = args[i].substring(0, args[i].indexOf('='));
            Path archivo = Path.of(args[i].substring(args[i].indexOf('=') + 1));
            String nombre = archivo.getFileName().toString().toLowerCase();

            String sinLimpiar;
            if (nombre.endsWith(".pdf")) {
                sinLimpiar = extractor.leerPdf(archivo);
            } else if (nombre.endsWith(".docx")) {
                sinLimpiar = extractor.leerDocx(archivo);
            } else if (nombre.endsWith(".pptx")) {
                sinLimpiar = extractor.leerPptx(archivo);
            } else {
                throw new IllegalArgumentException("Formato no soportado por el volcador: " + nombre);
            }
            String limpio = extractor.extraer(archivo, nombre);

            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("sin_limpiar", sinLimpiar);
            doc.put("limpio", limpio);
            doc.put("fragmentos_java", new ArrayList<>(Fragmentador.fragmentar(limpio)));
            salida.put(id, doc);
        }
        Files.writeString(Path.of(args[0]), new ObjectMapper().writeValueAsString(salida));
        System.out.println("Volcados " + salida.size() + " archivos en " + args[0]);
    }
}
