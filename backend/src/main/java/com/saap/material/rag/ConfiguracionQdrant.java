package com.saap.material.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// Datos de la base vectorial Qdrant (application.yml, saap.qdrant.*, que lee las variables de
// entorno SAAP_QDRANT_URL y SAAP_QDRANT_COLECCION).
//   url:         donde escucha Qdrant (con docker compose: http://localhost:6333)
//   coleccion:   nombre de la coleccion unica donde van los fragmentos de todos los estudiantes
//   dimensiones: largo de los vectores; tiene que coincidir con los embeddings (512)
@Component
@ConfigurationProperties(prefix = "saap.qdrant")
public class ConfiguracionQdrant {

    private String url = "http://localhost:6333";
    private String coleccion = "saap_corpus";
    private int dimensiones = 512;
    private int timeoutConexionSegundos = 3;
    private int timeoutLecturaSegundos = 15;

    public String urlEfectiva() {
        String efectiva = url == null || url.isBlank() ? "http://localhost:6333" : url.trim();
        return efectiva.endsWith("/") ? efectiva.substring(0, efectiva.length() - 1) : efectiva;
    }

    public String coleccionEfectiva() {
        return coleccion == null || coleccion.isBlank() ? "saap_corpus" : coleccion.trim();
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getColeccion() {
        return coleccion;
    }

    public void setColeccion(String coleccion) {
        this.coleccion = coleccion;
    }

    public int getDimensiones() {
        return dimensiones;
    }

    public void setDimensiones(int dimensiones) {
        this.dimensiones = dimensiones;
    }

    public int getTimeoutConexionSegundos() {
        return timeoutConexionSegundos;
    }

    public void setTimeoutConexionSegundos(int timeoutConexionSegundos) {
        this.timeoutConexionSegundos = timeoutConexionSegundos;
    }

    public int getTimeoutLecturaSegundos() {
        return timeoutLecturaSegundos;
    }

    public void setTimeoutLecturaSegundos(int timeoutLecturaSegundos) {
        this.timeoutLecturaSegundos = timeoutLecturaSegundos;
    }
}
