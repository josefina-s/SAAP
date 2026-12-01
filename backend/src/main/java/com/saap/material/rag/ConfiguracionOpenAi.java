package com.saap.material.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// Datos de la API de embeddings de OpenAI, tomados de application.yml (saap.openai.*), que a su
// vez los lee de variables de entorno o del archivo .env:
//   - endpoint: POST {base-url}/embeddings con "Authorization: Bearer <key>"
//   - modelo text-embedding-3-small: el mas barato de OpenAI (unos US$ 0,02 por millon de tokens)
//   - "dimensions": el modelo permite devolver vectores mas cortos que los 1536 originales; 512
//     alcanzan para buscar en un material personal, ocupan 3 veces menos y la busqueda es mas rapida.
// Una variable de entorno vacia se trata como "no definida".
@Component
@ConfigurationProperties(prefix = "saap.openai")
public class ConfiguracionOpenAi {

    public static final String BASE_URL_POR_DEFECTO = "https://api.openai.com/v1";
    public static final String MODELO_POR_DEFECTO = "text-embedding-3-small";
    public static final int DIMENSIONES_POR_DEFECTO = 512;

    private String apiKey = "";
    private String baseUrl = "";
    private String modelo = "";
    private int dimensiones = DIMENSIONES_POR_DEFECTO;
    private int timeoutConexionSegundos = 5;
    private int timeoutLecturaSegundos = 30;

    public boolean tieneApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String baseUrlEfectiva() {
        String url = baseUrl == null || baseUrl.isBlank() ? BASE_URL_POR_DEFECTO : baseUrl.trim();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    public String modeloEfectivo() {
        return modelo == null || modelo.isBlank() ? MODELO_POR_DEFECTO : modelo.trim();
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getModelo() {
        return modelo;
    }

    public void setModelo(String modelo) {
        this.modelo = modelo;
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
