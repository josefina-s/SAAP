package com.saap.material.model;

import org.springframework.data.mongodb.core.mapping.Field;

// Subdocumento "enlace" de un material de tipo VIDEO o ENLACE (docs/04-modelo-mongodb.md).
public class EnlaceMaterial {

    private String url;

    // Sitio de la URL (por ejemplo "youtube.com"), para mostrarlo en la lista.
    private String dominio;

    // Solo para videos; es opcional.
    @Field("duracion_min")
    private Integer duracionMin;

    public EnlaceMaterial() {
        // constructor vacio requerido por Spring Data
    }

    public EnlaceMaterial(String url, String dominio, Integer duracionMin) {
        this.url = url;
        this.dominio = dominio;
        this.duracionMin = duracionMin;
    }

    public String getUrl() {
        return url;
    }

    public String getDominio() {
        return dominio;
    }

    public Integer getDuracionMin() {
        return duracionMin;
    }
}
