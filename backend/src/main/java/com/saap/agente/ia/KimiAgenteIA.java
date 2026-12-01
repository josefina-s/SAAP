package com.saap.agente.ia;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.planificacion.motor.TipoPlan;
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

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// AgenteIA que usa la API de Kimi (Moonshot AI). Es el proveedor por defecto.
//
// La API es compatible con el formato de OpenAI: POST {base-url}/chat/completions con
// "Authorization: Bearer <api key>" (documentacion oficial: platform.kimi.ai).
// Se le pide siempre una respuesta en JSON (response_format = json_object) y se
// describe el formato en las instrucciones, como indica la guia del modo JSON.
//
// Decisiones, segun la documentacion:
//  - No se envia "temperature": para algunos modelos de Kimi el valor esta fijo y la API
//    rechaza otros, asi que se deja el que trae cada modelo.
//  - kimi-k2.6 piensa por defecto: se desactiva con {"thinking": {"type": "disabled"}} porque
//    para clasificar y redactar frases cortas no hace falta y la respuesta sale mucho mas rapido.
//  - kimi-k3 siempre razona: se le pide el esfuerzo minimo con "reasoning_effort": "low" y se
//    le deja mas margen de tokens, porque el razonamiento consume del mismo limite.
//  - Se usa "max_completion_tokens" (max_tokens esta marcado como obsoleto) y se verifica que
//    finish_reason no sea "length": un JSON cortado no se puede leer.
//
// Cualquier falla (sin API key, sin conexion, tiempo agotado, error HTTP, JSON invalido)
// se informa como AgenteNoDisponibleException y queda registrada en "ultimoError".
@Component
@ConditionalOnProperty(name = "saap.agente.proveedor", havingValue = "kimi", matchIfMissing = true)
public class KimiAgenteIA implements AgenteIA {

    private static final Logger log = LoggerFactory.getLogger(KimiAgenteIA.class);

    private static final int TOKENS_INTERPRETAR = 700;
    private static final int TOKENS_ALERTA = 500;
    private static final int TOKENS_RESUMEN = 1200;
    private static final int TOKENS_MATERIAL = 900;

    private final ConfiguracionKimi config;
    private final ObjectMapper json;
    private final RestClient cliente;
    private volatile String ultimoError;

    public KimiAgenteIA(ConfiguracionKimi config, ObjectMapper json) {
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
    public Interpretacion interpretar(String contextoJson, List<MensajeIA> historial, String mensaje) {
        JsonNode respuesta = completarJson(PromptsAgente.sistemaInterpretar(contextoJson), historial, mensaje, TOKENS_INTERPRETAR);
        return new Interpretacion(
            intencion(respuesta.path("intencion").asText()),
            texto(respuesta, "respuesta") == null ? "" : texto(respuesta, "respuesta"),
            tipoPlan(texto(respuesta, "tipoPlan")),
            fecha(texto(respuesta, "fecha")),
            hora(texto(respuesta, "horaInicio")),
            hora(texto(respuesta, "horaFin"))
        );
    }

    @Override
    public AlertaRedactada redactarAlerta(DesvioDetectado desvio) {
        Map<String, Object> pedido = new LinkedHashMap<>();
        pedido.put("tipo", desvio.tipo());
        pedido.put("textoBase", desvio.mensajeBase());
        pedido.put("sugerenciaBase", desvio.sugerenciaBase());
        pedido.put("datos", leerJsonONulo(desvio.datosJson()));
        JsonNode respuesta = completarJson(PromptsAgente.sistemaAlerta(), List.of(), escribirJson(pedido), TOKENS_ALERTA);

        String mensaje = texto(respuesta, "mensaje");
        String sugerencia = texto(respuesta, "sugerencia");
        if (mensaje == null || sugerencia == null) {
            throw fallo("La IA no devolvio el mensaje y la sugerencia de la alerta", null);
        }
        return new AlertaRedactada(mensaje, sugerencia);
    }

    @Override
    public String redactarResumen(String datosJson) {
        JsonNode respuesta = completarJson(PromptsAgente.sistemaResumen(), List.of(), datosJson, TOKENS_RESUMEN);
        String resumen = texto(respuesta, "resumen");
        if (resumen == null) {
            throw fallo("La IA no devolvio el resumen", null);
        }
        return resumen;
    }

    // RAG: la pregunta y los fragmentos viajan como JSON en el mensaje del USUARIO (son datos); las
    // reglas estan en el mensaje de sistema. Ver PromptsAgente.sistemaMaterial().
    @Override
    public RespuestaMaterial responderConMaterial(String pregunta, List<FragmentoMaterial> fragmentos) {
        List<Map<String, Object>> numerados = new ArrayList<>();
        for (int i = 0; i < fragmentos.size(); i++) {
            Map<String, Object> fragmento = new LinkedHashMap<>();
            fragmento.put("n", i + 1);
            fragmento.put("material", fragmentos.get(i).titulo());
            fragmento.put("texto", fragmentos.get(i).texto());
            numerados.add(fragmento);
        }
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("pregunta", pregunta);
        datos.put("fragmentos", numerados);

        JsonNode respuesta = completarJson(PromptsAgente.sistemaMaterial(), List.of(), escribirJson(datos), TOKENS_MATERIAL);

        boolean respondida = respuesta.path("respondida").asBoolean(false);
        String texto = texto(respuesta, "respuesta");
        if (respondida && texto == null) {
            throw fallo("La IA dijo que respondio pero no devolvio la respuesta", null);
        }
        return new RespuestaMaterial(respondida, texto == null ? "" : texto, posicionesDeFuentes(respuesta.path("fuentes"), fragmentos.size()));
    }

    // La IA numera los fragmentos desde 1; se devuelven las posiciones desde 0, sin repetir y descartando
    // todo lo que no sea un numero valido (la IA puede equivocarse: nunca se cita un fragmento que no existe).
    private List<Integer> posicionesDeFuentes(JsonNode fuentes, int cantidad) {
        List<Integer> posiciones = new ArrayList<>();
        if (fuentes.isArray()) {
            for (JsonNode fuente : fuentes) {
                int posicion = fuente.isInt() ? fuente.asInt() - 1 : -1;
                if (posicion >= 0 && posicion < cantidad && !posiciones.contains(posicion)) {
                    posiciones.add(posicion);
                }
            }
        }
        return posiciones;
    }

    @Override
    public EstadoAgente estado() {
        return new EstadoAgente("kimi", config.tieneApiKey(), config.modeloEfectivo(), ultimoError);
    }

    // ---- Llamada a la API ---------------------------------------------------

    // Envia la conversacion y devuelve el objeto JSON que respondio el modelo.
    // (Visible en el paquete para que PlanificacionConKimi, la variante comentada, pueda usarlo.)
    //
    // Reintenta UNA vez si el fallo parece pasajero (JSON invalido o cortado, respuesta vacia, error 5xx o
    // 429): con la API real de Kimi pasa de vez en cuando y la segunda vez suele salir bien. No se reintenta
    // un error de autenticacion o de pedido (no se arregla solo) ni un tiempo agotado (duplicaria la espera).
    JsonNode completarJson(String sistema, List<MensajeIA> historial, String mensajeUsuario, int tokensBase) {
        try {
            return completarJsonUnaVez(sistema, historial, mensajeUsuario, tokensBase);
        } catch (FalloPasajero ex) {
            log.info("Reintentando la llamada a Kimi: {}", ex.getMessage());
            return completarJsonUnaVez(sistema, historial, mensajeUsuario, tokensBase);
        }
    }

    private JsonNode completarJsonUnaVez(String sistema, List<MensajeIA> historial, String mensajeUsuario, int tokensBase) {
        if (!config.tieneApiKey()) {
            throw fallo("No hay API key de Kimi configurada (variable SAAP_KIMI_API_KEY)", null);
        }

        String modelo = config.modeloEfectivo();
        List<Map<String, String>> mensajes = new ArrayList<>();
        mensajes.add(Map.of("role", "system", "content", sistema));
        for (MensajeIA anterior : historial) {
            mensajes.add(Map.of("role", anterior.rol(), "content", anterior.contenido()));
        }
        mensajes.add(Map.of("role", "user", "content", mensajeUsuario));

        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("model", modelo);
        cuerpo.put("messages", mensajes);
        cuerpo.put("response_format", Map.of("type", "json_object"));
        cuerpo.put("max_completion_tokens", modelo.startsWith("kimi-k3") ? tokensBase * 4 : tokensBase);
        if (modelo.startsWith("kimi-k3")) {
            cuerpo.put("reasoning_effort", "low");
        } else if (modelo.startsWith("kimi-k2.6")) {
            cuerpo.put("thinking", Map.of("type", "disabled"));
        }

        String crudo;
        try {
            crudo = cliente.post()
                .uri("/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.getApiKey().trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(cuerpo)
                .retrieve()
                .body(String.class);
        } catch (RestClientResponseException ex) {
            int codigo = ex.getStatusCode().value();
            String motivo = "La API de Kimi respondio " + codigo + ": " + detalleDelError(ex);
            throw codigo >= 500 || codigo == 429 ? falloPasajero(motivo, ex) : fallo(motivo, ex);
        } catch (RestClientException ex) {
            throw fallo("No se pudo comunicar con la API de Kimi: " + ex.getMessage(), ex);
        }

        JsonNode contenido = leerContenido(crudo);
        ultimoError = null;
        return contenido;
    }

    private JsonNode leerContenido(String crudo) {
        try {
            JsonNode eleccion = json.readTree(crudo).path("choices").path(0);
            if ("length".equals(eleccion.path("finish_reason").asText())) {
                throw falloPasajero("La respuesta de la IA se corto por el limite de tokens", null);
            }
            String contenido = eleccion.path("message").path("content").asText("");
            if (contenido.isBlank()) {
                throw falloPasajero("La API de Kimi devolvio una respuesta vacia", null);
            }
            return json.readTree(sinMarcasDeCodigo(contenido));
        } catch (JsonProcessingException ex) {
            throw falloPasajero("La respuesta de la IA no es un JSON valido", ex);
        }
    }

    // Algunos modelos envuelven el JSON en un bloque de codigo (```json ... ```).
    private String sinMarcasDeCodigo(String contenido) {
        String limpio = contenido.trim();
        if (limpio.startsWith("```")) {
            int inicio = limpio.indexOf('\n');
            int fin = limpio.lastIndexOf("```");
            if (inicio >= 0 && fin > inicio) {
                limpio = limpio.substring(inicio + 1, fin).trim();
            }
        }
        return limpio;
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

    // Un fallo que vale la pena reintentar una vez (ver completarJson).
    private static class FalloPasajero extends AgenteNoDisponibleException {
        FalloPasajero(String motivo, Throwable causa) {
            super(motivo, causa);
        }
    }

    private FalloPasajero falloPasajero(String motivo, Throwable causa) {
        ultimoError = motivo;
        log.warn("Agente de IA (Kimi) no disponible: {}", motivo);
        return new FalloPasajero(motivo, causa);
    }

    private AgenteNoDisponibleException fallo(String motivo, Throwable causa) {
        ultimoError = motivo;
        log.warn("Agente de IA (Kimi) no disponible: {}", motivo);
        return causa == null ? new AgenteNoDisponibleException(motivo) : new AgenteNoDisponibleException(motivo, causa);
    }

    // ---- Lectura de los campos de la respuesta -----------------------------------

    private String texto(JsonNode nodo, String campo) {
        JsonNode valor = nodo.path(campo);
        if (valor.isMissingNode() || valor.isNull()) {
            return null;
        }
        String texto = valor.asText().trim();
        return texto.isEmpty() || texto.equalsIgnoreCase("null") ? null : texto;
    }

    // Una intencion desconocida se trata como charla: nunca se ejecuta nada por error.
    private Intencion intencion(String texto) {
        try {
            return Intencion.valueOf(texto.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Intencion.CONVERSAR;
        }
    }

    private TipoPlan tipoPlan(String texto) {
        if (texto == null) {
            return null;
        }
        try {
            return TipoPlan.valueOf(texto.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private LocalDate fecha(String texto) {
        try {
            return texto == null ? null : LocalDate.parse(texto);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private LocalTime hora(String texto) {
        try {
            return texto == null ? null : LocalTime.parse(texto);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private String escribirJson(Object objeto) {
        try {
            return json.writeValueAsString(objeto);
        } catch (JsonProcessingException ex) {
            throw fallo("No se pudo armar el pedido para la IA", ex);
        }
    }

    private Object leerJsonONulo(String texto) {
        try {
            return texto == null ? null : json.readTree(texto);
        } catch (JsonProcessingException ex) {
            return texto;
        }
    }
}
