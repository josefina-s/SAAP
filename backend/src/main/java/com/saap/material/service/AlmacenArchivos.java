package com.saap.material.service;

import com.saap.material.excepcion.AlmacenamientoException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

// Guarda los archivos subidos en la carpeta de uploads (SAAP_UPLOADS_DIR, por defecto ./uploads).
// Orden: {usuario}/{materia}/{uuid}.{extension}. El nombre en disco lo genera el sistema (nunca
// se usa el que manda el navegador), asi que no hay forma de escribir fuera de la carpeta.
@Component
public class AlmacenArchivos {

    private static final Logger log = LoggerFactory.getLogger(AlmacenArchivos.class);

    private final Path raiz;

    public AlmacenArchivos(@Value("${saap.uploads.dir}") String carpeta) {
        this.raiz = Path.of(carpeta).toAbsolutePath().normalize();
    }

    // Guarda el archivo y devuelve su ruta relativa a la carpeta de uploads (con "/").
    public String guardar(Integer usuarioId, Integer materiaId, MultipartFile archivo, String extension) {
        String relativa = usuarioId + "/" + materiaId + "/" + UUID.randomUUID() + "." + extension;
        Path destino = raiz.resolve(relativa);
        try {
            Files.createDirectories(destino.getParent());
            try (InputStream entrada = archivo.getInputStream()) {
                Files.copy(entrada, destino, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new AlmacenamientoException("No se pudo guardar el archivo", ex);
        }
        return relativa;
    }

    // Ruta completa de un archivo guardado, o null si ya no esta en el disco.
    // Verifica que no se salga de la carpeta de uploads, por si la ruta de la base estuviera alterada.
    public Path ubicar(String rutaRelativa) {
        Path ruta = raiz.resolve(rutaRelativa).normalize();
        if (!ruta.startsWith(raiz) || !Files.isRegularFile(ruta)) {
            return null;
        }
        return ruta;
    }

    // Borra el archivo; si ya no existe no pasa nada. Si falla, se registra pero no se corta
    // la operacion: lo importante es que el material deje de aparecer.
    public void borrar(String rutaRelativa) {
        Path ruta = raiz.resolve(rutaRelativa).normalize();
        if (!ruta.startsWith(raiz)) {
            return;
        }
        try {
            Files.deleteIfExists(ruta);
        } catch (IOException ex) {
            log.warn("No se pudo borrar el archivo {}: {}", rutaRelativa, ex.getMessage());
        }
    }
}
