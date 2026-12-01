package com.saap.material.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

// Tests del guardado de archivos en disco: nombres generados y proteccion contra salirse de la carpeta.
class AlmacenArchivosTest {

    @TempDir
    Path carpeta;

    private AlmacenArchivos almacen;

    @BeforeEach
    void preparar() {
        almacen = new AlmacenArchivos(carpeta.resolve("uploads").toString());
    }

    @Test
    void guardaElContenidoConUnNombreGeneradoPorElSistema() throws IOException {
        MockMultipartFile archivo = new MockMultipartFile("archivo", "nombre del navegador.pdf", "application/pdf", "contenido".getBytes(StandardCharsets.UTF_8));

        String ruta = almacen.guardar(7, 3, archivo, "pdf");

        assertThat(ruta).matches("7/3/[0-9a-f-]{36}\\.pdf");
        assertThat(ruta).doesNotContain("navegador");
        assertThat(Files.readString(almacen.ubicar(ruta))).isEqualTo("contenido");
    }

    @Test
    void dosArchivosConElMismoNombreNoSePisan() {
        MockMultipartFile a = new MockMultipartFile("archivo", "igual.pdf", null, "uno".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile b = new MockMultipartFile("archivo", "igual.pdf", null, "dos".getBytes(StandardCharsets.UTF_8));

        assertThat(almacen.guardar(1, 1, a, "pdf")).isNotEqualTo(almacen.guardar(1, 1, b, "pdf"));
    }

    @Test
    void unaRutaQueSaleDeLaCarpetaDeUploadsNoSeUbica() throws IOException {
        Files.writeString(carpeta.resolve("secreto.txt"), "no deberia leerse");

        assertThat(almacen.ubicar("../secreto.txt")).isNull();
        assertThat(almacen.ubicar("../../../../etc/passwd")).isNull();
        assertThat(almacen.ubicar("/etc/passwd")).isNull();
    }

    @Test
    void unaRutaQueSaleDeLaCarpetaNoSeBorra() throws IOException {
        Path fuera = carpeta.resolve("importante.txt");
        Files.writeString(fuera, "no borrar");

        almacen.borrar("../importante.txt");

        assertThat(fuera).exists();
    }

    @Test
    void ubicarUnArchivoInexistenteDevuelveNull() {
        assertThat(almacen.ubicar("1/1/no-existe.pdf")).isNull();
    }

    @Test
    void borrarUnArchivoInexistenteNoFalla() {
        almacen.borrar("1/1/no-existe.pdf"); // no tira excepcion
    }

    @Test
    void borrarEliminaElArchivo() {
        String ruta = almacen.guardar(1, 1, new MockMultipartFile("archivo", "a.pdf", null, new byte[5]), "pdf");

        almacen.borrar(ruta);

        assertThat(almacen.ubicar(ruta)).isNull();
    }
}
