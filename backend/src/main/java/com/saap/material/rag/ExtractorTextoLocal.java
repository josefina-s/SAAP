package com.saap.material.rag;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.stereotype.Component;

// Extractor para .txt y .md: el archivo ya es texto, asi que se lee en la propia maquina, sin API.
// Se intenta UTF-8; si el archivo no es UTF-8 valido (por ejemplo, un .txt viejo de Windows en
// ISO-8859-1) se lee como ISO-8859-1 para no perder las tildes.
@Component
public class ExtractorTextoLocal implements ExtractorTexto {

    private static final Set<String> EXTENSIONES = Set.of("txt", "md");

    @Override
    public boolean soporta(String extension) {
        return EXTENSIONES.contains(extension);
    }

    @Override
    public String extraer(Path archivo, String nombreOriginal) {
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(archivo);
        } catch (IOException ex) {
            throw new ExtraccionTextoException("No se pudo leer el archivo " + nombreOriginal, ex);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        } catch (CharacterCodingException ex) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }
}
