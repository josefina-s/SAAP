package com.saap.material.rag;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// Corpus de conocimiento en Qdrant (base de datos vectorial), usando su API REST. Igual que
// OpenAiEmbeddings y Kimi: llamadas HTTP comunes, sin librerias nuevas.
//
// Hay UNA coleccion (saap_corpus) para todos los estudiantes; cada punto es un fragmento:
//   id      = UUID calculado a partir de (material, orden): guardar dos veces el mismo fragmento lo reemplaza
//   vector  = el embedding (512 numeros, distancia Cosine)
//   payload = usuario_id, materia_id, unidad_id, material_id, titulo, orden, texto, modelo
// Toda consulta lleva un filtro por usuario_id: un estudiante nunca recupera fragmentos de otro.
//
// Endpoints de Qdrant que se usan:
//   GET/PUT /collections/{c}                 existe? / crear con vectores 512 Cosine
//   PUT     /collections/{c}/index           indices de payload (usuario_id, materia_id, material_id)
//   PUT     /collections/{c}/points          guardar fragmentos
//   POST    /collections/{c}/points/search   buscar (con score_threshold y filtro)
//   POST    /collections/{c}/points/delete   borrar por filtro
//   POST    /collections/{c}/points/count    contar por filtro
@Component
@ConditionalOnProperty(name = "saap.vectores", havingValue = "qdrant", matchIfMissing = true)
public class QdrantAlmacenVectorial implements AlmacenVectorial {

    private static final Logger log = LoggerFactory.getLogger(QdrantAlmacenVectorial.class);

    // Cuantos fragmentos se mandan en cada pedido de guardado.
    static final int PUNTOS_POR_PEDIDO = 64;

    private final ConfiguracionQdrant config;
    private final ObjectMapper json;
    private final RestClient cliente;
    // Una vez que se confirma que la coleccion existe no se vuelve a preguntar.
    private final AtomicBoolean coleccionLista = new AtomicBoolean(false);

    public QdrantAlmacenVectorial(ConfiguracionQdrant config, ObjectMapper json) {
        this.config = config;
        this.json = json;
        HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(config.getTimeoutConexionSegundos()))
            .build();
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
        fabrica.setReadTimeout(Duration.ofSeconds(config.getTimeoutLecturaSegundos()));
        this.cliente = RestClient.builder().requestFactory(fabrica).baseUrl(config.urlEfectiva()).build();
    }

    // Al arrancar el backend se crea la coleccion si no existe. Si Qdrant no esta levantado NO se
    // corta el arranque: el sistema sigue funcionando y la coleccion se crea en el primer uso.
    @EventListener(ApplicationReadyEvent.class)
    public void prepararAlArrancar() {
        try {
            asegurarColeccion();
        } catch (CorpusNoDisponibleException ex) {
            log.warn("Qdrant no esta disponible al arrancar ({}). El corpus de conocimiento no se podra usar hasta que se levante.", ex.getMessage());
        }
    }

    // ---- AlmacenVectorial ----------------------------------------------------------------------

    @Override
    public void guardar(List<Fragmento> fragmentos) {
        if (fragmentos.isEmpty()) {
            return;
        }
        asegurarColeccion();
        for (int desde = 0; desde < fragmentos.size(); desde += PUNTOS_POR_PEDIDO) {
            List<Map<String, Object>> puntos = new ArrayList<>();
            for (Fragmento f : fragmentos.subList(desde, Math.min(desde + PUNTOS_POR_PEDIDO, fragmentos.size()))) {
                puntos.add(punto(f));
            }
            llamar("PUT", "/points?wait=true", Map.of("points", puntos));
        }
    }

    @Override
    public List<FragmentoEncontrado> buscar(Integer usuarioId, Integer materiaId, float[] vectorPregunta, String modelo,
                                            int limite, double umbral) {
        asegurarColeccion();
        List<Object> condiciones = new ArrayList<>();
        condiciones.add(coincide("usuario_id", usuarioId)); // SIEMPRE por usuario
        condiciones.add(coincide("modelo", modelo));
        if (materiaId != null) {
            condiciones.add(coincide("materia_id", materiaId));
        }
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("vector", vectorPregunta);
        cuerpo.put("limit", limite);
        cuerpo.put("score_threshold", umbral);
        cuerpo.put("with_payload", true);
        cuerpo.put("filter", Map.of("must", condiciones));

        JsonNode resultado = llamar("POST", "/points/search", cuerpo).path("result");
        List<FragmentoEncontrado> encontrados = new ArrayList<>();
        for (JsonNode p : resultado) {
            JsonNode datos = p.path("payload");
            encontrados.add(new FragmentoEncontrado(
                datos.path("material_id").asText(),
                datos.path("titulo").asText(),
                datos.path("materia_id").isNumber() ? datos.path("materia_id").asInt() : null,
                datos.path("unidad_id").isNumber() ? datos.path("unidad_id").asInt() : null,
                datos.path("orden").asInt(),
                datos.path("texto").asText(),
                p.path("score").asDouble()));
        }
        return encontrados; // Qdrant ya los devuelve de mayor a menor similitud
    }

    @Override
    public void borrarDeMaterial(Integer usuarioId, String materialId) {
        asegurarColeccion();
        llamar("POST", "/points/delete?wait=true", Map.of("filter", filtroDeMaterial(usuarioId, materialId)));
    }

    @Override
    public long contarDeMaterial(Integer usuarioId, String materialId) {
        return contar(filtroDeMaterial(usuarioId, materialId));
    }

    @Override
    public long contarDeUsuario(Integer usuarioId) {
        return contar(Map.of("must", List.of(coincide("usuario_id", usuarioId))));
    }

    @Override
    public boolean disponible() {
        try {
            cliente.get().uri("/collections").retrieve().toBodilessEntity();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    // ---- Coleccion -----------------------------------------------------------------------------

    // Crea la coleccion y sus indices si no existen. Es seguro llamarla muchas veces.
    void asegurarColeccion() {
        if (coleccionLista.get()) {
            return;
        }
        try {
            cliente.get().uri("/collections/{c}", config.coleccionEfectiva()).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 404) {
                throw fallo("Qdrant respondio " + ex.getStatusCode().value(), ex);
            }
            crearColeccion();
        } catch (RestClientException ex) {
            throw fallo("No se pudo comunicar con Qdrant en " + config.urlEfectiva(), ex);
        }
        coleccionLista.set(true);
    }

    private void crearColeccion() {
        Map<String, Object> vectores = new LinkedHashMap<>();
        vectores.put("size", config.getDimensiones());
        vectores.put("distance", "Cosine");
        llamar("PUT", "", Map.of("vectors", vectores));
        crearIndice("usuario_id", "integer");
        crearIndice("materia_id", "integer");
        crearIndice("material_id", "keyword");
        log.info("Coleccion de Qdrant '{}' creada ({} dimensiones, Cosine)", config.coleccionEfectiva(), config.getDimensiones());
    }

    private void crearIndice(String campo, String tipo) {
        llamar("PUT", "/index?wait=true", Map.of("field_name", campo, "field_schema", tipo));
    }

    // ---- Ayudas --------------------------------------------------------------------------------

    private long contar(Map<String, Object> filtro) {
        asegurarColeccion();
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("filter", filtro);
        cuerpo.put("exact", true);
        return llamar("POST", "/points/count", cuerpo).path("result").path("count").asLong(0);
    }

    private Map<String, Object> punto(Fragmento f) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("usuario_id", f.getUsuarioId());
        datos.put("materia_id", f.getMateriaId());
        datos.put("unidad_id", f.getUnidadId());
        datos.put("material_id", f.getMaterialId());
        datos.put("titulo", f.getTitulo());
        datos.put("orden", f.getOrden());
        datos.put("texto", f.getTexto());
        datos.put("modelo", f.getModelo());
        Map<String, Object> punto = new LinkedHashMap<>();
        punto.put("id", idDelPunto(f.getMaterialId(), f.getOrden()));
        punto.put("vector", f.getVector());
        punto.put("payload", datos);
        return punto;
    }

    // Qdrant pide ids numericos o UUID. El mismo material y orden dan siempre el mismo UUID, asi
    // que reindexar sobrescribe los puntos en vez de duplicarlos.
    static String idDelPunto(String materialId, int orden) {
        return UUID.nameUUIDFromBytes((materialId + ":" + orden).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private Map<String, Object> filtroDeMaterial(Integer usuarioId, String materialId) {
        return Map.of("must", List.of(coincide("usuario_id", usuarioId), coincide("material_id", materialId)));
    }

    private Map<String, Object> coincide(String campo, Object valor) {
        return Map.of("key", campo, "match", Map.of("value", valor));
    }

    // Hace el pedido a /collections/{coleccion}{sufijo} y devuelve el JSON de la respuesta.
    private JsonNode llamar(String metodo, String sufijo, Object cuerpo) {
        String ruta = "/collections/" + config.coleccionEfectiva() + sufijo;
        try {
            RestClient.RequestBodySpec pedido = cliente.method(org.springframework.http.HttpMethod.valueOf(metodo))
                .uri(ruta)
                .contentType(MediaType.APPLICATION_JSON);
            String crudo = pedido.body(cuerpo).retrieve().body(String.class);
            return crudo == null || crudo.isBlank() ? json.createObjectNode() : json.readTree(crudo);
        } catch (RestClientResponseException ex) {
            throw fallo("Qdrant respondio " + ex.getStatusCode().value() + ": " + resumen(ex.getResponseBodyAsString()), ex);
        } catch (RestClientException ex) {
            throw fallo("No se pudo comunicar con Qdrant en " + config.urlEfectiva(), ex);
        } catch (JsonProcessingException ex) {
            throw fallo("La respuesta de Qdrant no es un JSON valido", ex);
        }
    }

    private String resumen(String cuerpo) {
        return cuerpo.length() > 200 ? cuerpo.substring(0, 200) : cuerpo;
    }

    private CorpusNoDisponibleException fallo(String motivo, Throwable causa) {
        log.warn("Qdrant no disponible: {}", motivo);
        return new CorpusNoDisponibleException(motivo, causa);
    }
}
