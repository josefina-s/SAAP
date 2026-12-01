package com.saap.material.rag;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// Embeddings reales con la API de OpenAI (modelo text-embedding-3-small).
//
// La llamada es un POST a {base-url}/embeddings con este cuerpo:
//   { "model": "text-embedding-3-small", "input": ["texto 1", "texto 2"], "dimensions": 512,
//     "encoding_format": "float" }
// y OpenAI responde { "data": [ { "index": 0, "embedding": [0.01, -0.03, ...] }, ... ] }.
// Es una llamada HTTPS comun, igual que la de Kimi: no hace falta ninguna libreria nueva.
@Component
@ConditionalOnProperty(name = "saap.rag.embeddings", havingValue = "openai", matchIfMissing = true)
public class OpenAiEmbeddings implements ProveedorEmbeddings {

    private static final Logger log = LoggerFactory.getLogger(OpenAiEmbeddings.class);

    // Cuantos textos se mandan en cada pedido (la API acepta mas, pero asi cada pedido es chico).
    static final int TEXTOS_POR_PEDIDO = 64;

    private final ConfiguracionOpenAi config;
    private final ObjectMapper json;
    private final RestClient cliente;

    public OpenAiEmbeddings(ConfiguracionOpenAi config, ObjectMapper json) {
        this.config = config;
        this.json = json;
        HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(config.getTimeoutConexionSegundos()))
            .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(config.getTimeoutLecturaSegundos()));
        this.cliente = RestClient.builder()
            .requestFactory(fabrica)
            .baseUrl(config.baseUrlEfectiva())
            .build();
    }

    @Override
    public List<float[]> generar(List<String> textos) {
        if (textos.isEmpty()) {
            return List.of();
        }
        if (!config.tieneApiKey()) {
            throw fallo("No hay API key de OpenAI configurada (variable SAAP_OPENAI_API_KEY)", null);
        }
        List<float[]> vectores = new ArrayList<>();
        for (int desde = 0; desde < textos.size(); desde += TEXTOS_POR_PEDIDO) {
            List<String> lote = textos.subList(desde, Math.min(desde + TEXTOS_POR_PEDIDO, textos.size()));
            vectores.addAll(pedirLote(lote));
        }
        return vectores;
    }

    // Incluye las dimensiones: dos configuraciones distintas del mismo modelo no son comparables.
    @Override
    public String modelo() {
        return config.modeloEfectivo() + "-" + config.getDimensiones();
    }

    private List<float[]> pedirLote(List<String> lote) {
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("model", config.modeloEfectivo());
        cuerpo.put("input", lote);
        cuerpo.put("dimensions", config.getDimensiones());
        cuerpo.put("encoding_format", "float");

        String crudo;
        try {
            crudo = cliente.post()
                .uri("/embeddings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.getApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(cuerpo)
                .retrieve()
                .body(String.class);
        } catch (RestClientResponseException ex) {
            throw fallo("La API de OpenAI respondio " + ex.getStatusCode().value() + ": " + detalleDelError(ex), ex);
        } catch (RestClientException ex) {
            throw fallo("No se pudo comunicar con la API de OpenAI: " + ex.getMessage(), ex);
        }
        return leerVectores(crudo, lote.size());
    }

    // La API devuelve cada vector con su "index"; se ordenan por ese indice para que el vector i
    // corresponda siempre al texto i.
    private List<float[]> leerVectores(String crudo, int esperados) {
        try {
            JsonNode datos = json.readTree(crudo).path("data");
            if (!datos.isArray() || datos.size() != esperados) {
                throw fallo("OpenAI devolvio una cantidad de vectores distinta a la pedida (" + datos.size() + " de " + esperados + ")", null);
            }
            float[][] ordenados = new float[esperados][];
            for (JsonNode dato : datos) {
                int indice = dato.path("index").asInt(-1);
                JsonNode numeros = dato.path("embedding");
                if (indice < 0 || indice >= esperados || ordenados[indice] != null || !numeros.isArray()) {
                    throw fallo("OpenAI devolvio un vector con un formato inesperado", null);
                }
                if (numeros.size() != config.getDimensiones()) {
                    throw fallo("OpenAI devolvio un vector de " + numeros.size() + " dimensiones y se esperaban " + config.getDimensiones(), null);
                }
                float[] vector = new float[numeros.size()];
                for (int i = 0; i < vector.length; i++) {
                    vector[i] = (float) numeros.get(i).asDouble();
                }
                ordenados[indice] = vector;
            }
            return List.of(ordenados);
        } catch (JsonProcessingException ex) {
            throw fallo("La respuesta de OpenAI no es un JSON valido", ex);
        }
    }

    private String detalleDelError(RestClientResponseException ex) {
        try {
            String mensaje = json.readTree(ex.getResponseBodyAsString()).path("error").path("message").asText("");
            if (!mensaje.isBlank()) {
                return mensaje;
            }
        } catch (JsonProcessingException | RuntimeException ignorada) {
            // el cuerpo no era JSON: se usa el texto tal cual
        }
        String cuerpo = ex.getResponseBodyAsString();
        return cuerpo.length() > 200 ? cuerpo.substring(0, 200) : cuerpo;
    }

    private EmbeddingsNoDisponibleException fallo(String motivo, Throwable causa) {
        log.warn("Embeddings (OpenAI) no disponibles: {}", motivo);
        return causa == null ? new EmbeddingsNoDisponibleException(motivo) : new EmbeddingsNoDisponibleException(motivo, causa);
    }
}
