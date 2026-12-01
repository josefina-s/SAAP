package com.saap.material.model;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Archivos que se pueden subir (CU-08): PDF, Word, PowerPoint, Excel, imagenes y texto (txt, md).
// El tipo de contenido se deduce de la extension, nunca de lo que declare el navegador.
// No se admite SVG ni HTML: se podrian abrir en el navegador y ejecutar codigo.
public final class ExtensionesPermitidas {

    private static final Map<String, String> MIME_POR_EXTENSION = Map.ofEntries(
        Map.entry("pdf", "application/pdf"),
        Map.entry("doc", "application/msword"),
        Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        Map.entry("ppt", "application/vnd.ms-powerpoint"),
        Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        Map.entry("xls", "application/vnd.ms-excel"),
        Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        Map.entry("png", "image/png"),
        Map.entry("jpg", "image/jpeg"),
        Map.entry("jpeg", "image/jpeg"),
        Map.entry("gif", "image/gif"),
        Map.entry("webp", "image/webp"),
        // Texto plano y Markdown: se pueden indexar para el RAG sin usar ninguna API (ver docs/12-plan-rag.md).
        Map.entry("txt", "text/plain"),
        Map.entry("md", "text/markdown")
    );

    // Los que el navegador puede mostrar sin descargarlos (version minima del demo: PDF e imagenes).
    private static final Set<String> ABRIBLES_EN_NAVEGADOR = Set.of("pdf", "png", "jpg", "jpeg", "gif", "webp");

    // Los que tienen texto que se puede extraer y agregar al corpus de conocimiento (RAG): PDF, Word y
    // PowerPoint (los lee Kimi) y txt / md (se leen en la propia maquina). Tiene que coincidir con lo que
    // soportan los ExtractorTexto (hay un test que lo verifica). Excel e imagenes no se pueden agregar.
    private static final Set<String> INDEXABLES = Set.of("pdf", "doc", "docx", "ppt", "pptx", "txt", "md");

    private ExtensionesPermitidas() {
    }

    public static boolean esPermitida(String extension) {
        return MIME_POR_EXTENSION.containsKey(extension);
    }

    public static boolean esIndexable(String extension) {
        return INDEXABLES.contains(extension);
    }

    public static String indexablesLegible() {
        return "PDF, Word, PowerPoint y archivos de texto (.txt, .md)";
    }

    public static String mimeDe(String extension) {
        return MIME_POR_EXTENSION.getOrDefault(extension, "application/octet-stream");
    }

    public static boolean seAbreEnNavegador(String extension) {
        return ABRIBLES_EN_NAVEGADOR.contains(extension);
    }

    // "archivo.PDF" -> "pdf"; sin extension -> ""
    public static String extensionDe(String nombre) {
        int punto = nombre.lastIndexOf('.');
        return punto < 0 ? "" : nombre.substring(punto + 1).toLowerCase(Locale.ROOT);
    }

    // Para mostrar en el mensaje de error: "doc, docx, gif, ..."
    public static String listaLegible() {
        return String.join(", ", MIME_POR_EXTENSION.keySet().stream().sorted().toList());
    }
}
