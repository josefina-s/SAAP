package com.saap.material.model;

import org.springframework.data.mongodb.core.mapping.Field;

// Subdocumento "archivo" de un material de tipo ARCHIVO (docs/04-modelo-mongodb.md).
// El binario esta en la carpeta de uploads; aca solo queda su metadata y la ruta.
public class ArchivoMaterial {

    @Field("nombre_original")
    private String nombreOriginal;

    private String extension;

    @Field("mime_type")
    private String mimeType;

    @Field("tamanio_kb")
    private long tamanioKb;

    // Ruta relativa dentro de la carpeta de uploads, por ejemplo "12/5/3f2a....pdf".
    private String ruta;

    public ArchivoMaterial() {
        // constructor vacio requerido por Spring Data
    }

    public ArchivoMaterial(String nombreOriginal, String extension, String mimeType, long tamanioKb, String ruta) {
        this.nombreOriginal = nombreOriginal;
        this.extension = extension;
        this.mimeType = mimeType;
        this.tamanioKb = tamanioKb;
        this.ruta = ruta;
    }

    public String getNombreOriginal() {
        return nombreOriginal;
    }

    public String getExtension() {
        return extension;
    }

    public String getMimeType() {
        return mimeType;
    }

    public long getTamanioKb() {
        return tamanioKb;
    }

    public String getRuta() {
        return ruta;
    }
}
