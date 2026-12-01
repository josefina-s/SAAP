package com.saap.agente.ia;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// Datos de la API de Kimi (Moonshot AI), tomados de application.yml (saap.kimi.*), que a su vez
// los lee de variables de entorno o del archivo .env. Los datos por defecto se confirmaron en la
// documentacion oficial (platform.kimi.ai) el 2026-10-21:
//   - endpoint internacional: https://api.moonshot.ai/v1 (la API es compatible con el formato de OpenAI)
//   - modelos: kimi-k3 (el principal; es el que se usa por defecto), kimi-k3.1-pro y los de la serie K2.
//     Reconfirmado el 2026-11-07: kimi-k2.6 ya no se ofrece a cuentas registradas desde el 1/11/2026 y se
//     retira a fines de diciembre, asi que una cuenta nueva solo puede usar la serie K3.
// Una variable de entorno vacia (por ejemplo "SAAP_KIMI_MODEL=") se trata como "no definida".
@Component
@ConfigurationProperties(prefix = "saap.kimi")
public class ConfiguracionKimi {

    public static final String BASE_URL_POR_DEFECTO = "https://api.moonshot.ai/v1";
    public static final String MODELO_POR_DEFECTO = "kimi-k3";

    private String apiKey = "";
    private String baseUrl = "";
    private String modelo = "";
    private int timeoutConexionSegundos = 5;
    private int timeoutLecturaSegundos = 60;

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
