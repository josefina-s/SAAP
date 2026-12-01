package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// Los .txt y .md se leen en la propia maquina: no hace falta ninguna API.
class ExtractorTextoLocalTest {

    private final ExtractorTextoLocal extractor = new ExtractorTextoLocal();

    @TempDir
    Path carpeta;

    @Test
    void soloSoportaTextoPlanoYMarkdown() {
        assertThat(extractor.soporta("txt")).isTrue();
        assertThat(extractor.soporta("md")).isTrue();
        assertThat(extractor.soporta("pdf")).isFalse();
        assertThat(extractor.soporta("docx")).isFalse();
    }

    @Test
    void leeElTextoEnUtf8ConSusAcentos() throws IOException {
        Path archivo = carpeta.resolve("notas.txt");
        Files.writeString(archivo, "La derivación es el límite del cociente incremental.", StandardCharsets.UTF_8);

        assertThat(extractor.extraer(archivo, "notas.txt")).isEqualTo("La derivación es el límite del cociente incremental.");
    }

    @Test
    void siElArchivoNoEsUtf8SeLeeComoLatin1ParaNoPerderLasTildes() throws IOException {
        // los .txt guardados por programas viejos de Windows suelen estar en ISO-8859-1
        Path archivo = carpeta.resolve("viejo.txt");
        Files.write(archivo, "Función límite".getBytes(StandardCharsets.ISO_8859_1));

        assertThat(extractor.extraer(archivo, "viejo.txt")).isEqualTo("Función límite");
    }

    @Test
    void unArchivoVacioDaTextoVacioYNoFalla() throws IOException {
        Path archivo = carpeta.resolve("vacio.md");
        Files.writeString(archivo, "");

        assertThat(extractor.extraer(archivo, "vacio.md")).isEmpty();
    }

    @Test
    void siElArchivoNoExisteSeInformaConUnaExcepcionPropia() {
        assertThatThrownBy(() -> extractor.extraer(carpeta.resolve("no-existe.txt"), "no-existe.txt"))
            .isInstanceOf(ExtraccionTextoException.class)
            .hasMessageContaining("no-existe.txt");
    }
}
