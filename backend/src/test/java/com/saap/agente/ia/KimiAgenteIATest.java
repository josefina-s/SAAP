package com.saap.agente.ia;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.saap.planificacion.motor.TipoPlan;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Tests del cliente de Kimi contra un servidor HTTP local que imita la API (formato de
// chat completions). No se llama a la API real. Se comprueba que el pedido tenga la forma
// que indica la documentacion oficial y que cualquier falla se informe como "no disponible".
class KimiAgenteIATest {

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());

    private HttpServer servidor;
    private final AtomicReference<String> cuerpoRecibido = new AtomicReference<>();
    private final AtomicReference<String> autorizacionRecibida = new AtomicReference<>();
    private final AtomicReference<String> rutaRecibida = new AtomicReference<>();
    private final AtomicInteger pedidos = new AtomicInteger();

    // Lo que responde el servidor falso.
    private volatile int estadoRespuesta = 200;
    private volatile String cuerpoRespuesta = "";
    private volatile long demoraMilisegundos = 0;
    // Si no es null, el PRIMER pedido recibe esta respuesta (y los siguientes la de arriba): sirve para probar el reintento.
    private volatile Integer estadoPrimerPedido = null;
    private volatile String cuerpoPrimerPedido = null;

    @BeforeEach
    void levantarServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        servidor.createContext("/v1/chat/completions", intercambio -> {
            int numeroDePedido = pedidos.incrementAndGet();
            rutaRecibida.set(intercambio.getRequestURI().getPath());
            autorizacionRecibida.set(intercambio.getRequestHeaders().getFirst("Authorization"));
            cuerpoRecibido.set(new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (demoraMilisegundos > 0) {
                try {
                    Thread.sleep(demoraMilisegundos);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            boolean esElPrimeroEspecial = numeroDePedido == 1 && estadoPrimerPedido != null;
            byte[] bytes = (esElPrimeroEspecial ? cuerpoPrimerPedido : cuerpoRespuesta).getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json");
            intercambio.sendResponseHeaders(esElPrimeroEspecial ? estadoPrimerPedido : estadoRespuesta, bytes.length);
            intercambio.getResponseBody().write(bytes);
            intercambio.close();
        });
        servidor.start();
    }

    @AfterEach
    void apagarServidor() {
        servidor.stop(0);
    }

    // ---- helpers ----------------------------------------------------------

    private ConfiguracionKimi configuracion(String apiKey, String modelo) {
        ConfiguracionKimi config = new ConfiguracionKimi();
        config.setApiKey(apiKey);
        config.setBaseUrl("http://localhost:" + servidor.getAddress().getPort() + "/v1");
        config.setModelo(modelo);
        config.setTimeoutConexionSegundos(2);
        config.setTimeoutLecturaSegundos(2);
        return config;
    }

    private KimiAgenteIA agente() {
        return new KimiAgenteIA(configuracion("clave-de-prueba", "kimi-k2.6"), json);
    }

    // Respuesta con la forma de la API: el JSON del modelo va como texto en message.content.
    private String completarConContenido(String contenido) throws Exception {
        return json.writeValueAsString(java.util.Map.of(
            "choices", List.of(java.util.Map.of("finish_reason", "stop", "message", java.util.Map.of("role", "assistant", "content", contenido)))));
    }

    private String completarConContenidoSeguro(String contenido) {
        try {
            return completarConContenido(contenido);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private JsonNode pedido() throws Exception {
        return json.readTree(cuerpoRecibido.get());
    }

    // ---- interpretar: forma del pedido ---------------------------------------------

    @Test
    void elPedidoSigueLaDocumentacionOficialDeKimi() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"Hola\"}");

        agente().interpretar("{\"hoy\":\"2026-10-26\"}", List.of(MensajeIA.delUsuario("hola"), MensajeIA.delAgente("¡Hola!")), "armame un plan");

        assertThat(rutaRecibida.get()).isEqualTo("/v1/chat/completions");
        assertThat(autorizacionRecibida.get()).isEqualTo("Bearer clave-de-prueba");
        JsonNode cuerpo = pedido();
        assertThat(cuerpo.path("model").asText()).isEqualTo("kimi-k2.6");
        assertThat(cuerpo.path("response_format").path("type").asText()).isEqualTo("json_object");
        assertThat(cuerpo.path("max_completion_tokens").asInt()).isPositive();
        assertThat(cuerpo.has("max_tokens")).isFalse(); // esta marcado como obsoleto
        assertThat(cuerpo.has("temperature")).isFalse(); // algunos modelos de Kimi tienen la temperatura fija
        assertThat(cuerpo.path("thinking").path("type").asText()).isEqualTo("disabled");
        assertThat(cuerpo.has("reasoning_effort")).isFalse();
    }

    @Test
    void elPromptRechazaCualquierTemaAjenoALaPlanificacionConEjemplos() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"Hola\"}");

        agente().interpretar("{}", List.of(), "hola");

        String sistema = pedido().path("messages").path(0).path("content").asText();
        assertThat(sistema).contains("recetas").contains("código").contains("salud").contains("cualquier otro tema");
        // CONVERSAR no es una puerta para responder otras cosas
        assertThat(sistema).contains("Nunca respondas");
    }

    @Test
    void elMensajeDeSistemaFijaElAlcanceYLlevaElContexto() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"Hola\"}");

        agente().interpretar("{\"hoy\":\"2026-10-26\",\"materias\":[]}", List.of(), "hola");

        JsonNode mensajes = pedido().path("messages");
        assertThat(mensajes.path(0).path("role").asText()).isEqualTo("system");
        String sistema = mensajes.path(0).path("content").asText();
        assertThat(sistema).contains("FUERA_DE_ALCANCE").contains("Hacer una tarea, un trabajo práctico o un examen completo").contains("motor de planificación");
        assertThat(sistema).contains("{\"hoy\":\"2026-10-26\",\"materias\":[]}");
        assertThat(sistema).contains("JSON"); // el formato se describe en el pedido (modo JSON de Kimi)
    }

    @Test
    void elHistorialVaEnOrdenYElMensajeNuevoAlFinal() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"ok\"}");

        agente().interpretar("{}", List.of(MensajeIA.delUsuario("uno"), MensajeIA.delAgente("dos")), "tres");

        JsonNode mensajes = pedido().path("messages");
        assertThat(mensajes).hasSize(4);
        assertThat(mensajes.path(1).path("role").asText()).isEqualTo("user");
        assertThat(mensajes.path(1).path("content").asText()).isEqualTo("uno");
        assertThat(mensajes.path(2).path("role").asText()).isEqualTo("assistant");
        assertThat(mensajes.path(3).path("role").asText()).isEqualTo("user");
        assertThat(mensajes.path(3).path("content").asText()).isEqualTo("tres");
    }

    @Test
    void conKimiK3SePideRazonamientoMinimoYMasMargenDeTokens() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"ok\"}");
        KimiAgenteIA agenteK3 = new KimiAgenteIA(configuracion("clave", "kimi-k3"), json);

        agenteK3.interpretar("{}", List.of(), "hola");

        JsonNode cuerpo = pedido();
        assertThat(cuerpo.path("reasoning_effort").asText()).isEqualTo("low");
        assertThat(cuerpo.has("thinking")).isFalse();
        assertThat(cuerpo.path("max_completion_tokens").asInt()).isGreaterThan(1000);
    }

    // ---- interpretar: lectura de la respuesta -------------------------------------------

    @Test
    void seLeenLaIntencionYSusParametros() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"BLOQUEAR_DIA\",\"respuesta\":\"Entendido\",\"tipoPlan\":null,"
            + "\"fecha\":\"2026-10-27\",\"horaInicio\":\"13:00\",\"horaFin\":\"20:00\"}");

        Interpretacion resultado = agente().interpretar("{}", List.of(), "el martes a la tarde no puedo");

        assertThat(resultado.intencion()).isEqualTo(Intencion.BLOQUEAR_DIA);
        assertThat(resultado.respuesta()).isEqualTo("Entendido");
        assertThat(resultado.fecha()).isEqualTo(LocalDate.of(2026, 10, 27));
        assertThat(resultado.horaInicio()).isEqualTo(LocalTime.of(13, 0));
        assertThat(resultado.horaFin()).isEqualTo(LocalTime.of(20, 0));
        assertThat(resultado.tipoPlan()).isNull();
    }

    @Test
    void seLeeElTipoDePlan() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"GENERAR_PLAN\",\"respuesta\":\"Dale\",\"tipoPlan\":\"APRENDIZAJE\"}");

        Interpretacion resultado = agente().interpretar("{}", List.of(), "armame un plan parejo");

        assertThat(resultado.intencion()).isEqualTo(Intencion.GENERAR_PLAN);
        assertThat(resultado.tipoPlan()).isEqualTo(TipoPlan.APRENDIZAJE);
    }

    @Test
    void unaIntencionDesconocidaSeTrataComoCharlaYNuncaSeEjecutaNada() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"BORRAR_TODO\",\"respuesta\":\"Listo\"}");

        assertThat(agente().interpretar("{}", List.of(), "borrá todo").intencion()).isEqualTo(Intencion.CONVERSAR);
    }

    @Test
    void losParametrosInvalidosQuedanEnNull() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"BLOQUEAR_DIA\",\"respuesta\":\"x\",\"tipoPlan\":\"OTRO\","
            + "\"fecha\":\"el martes\",\"horaInicio\":\"tarde\",\"horaFin\":\"null\"}");

        Interpretacion resultado = agente().interpretar("{}", List.of(), "el martes no puedo");

        assertThat(resultado.tipoPlan()).isNull();
        assertThat(resultado.fecha()).isNull();
        assertThat(resultado.horaInicio()).isNull();
        assertThat(resultado.horaFin()).isNull();
    }

    @Test
    void siElModeloEnvuelveElJsonEnUnBloqueDeCodigoSeLee() throws Exception {
        cuerpoRespuesta = completarConContenido("```json\n{\"intencion\":\"RESUMEN\",\"respuesta\":\"Dale\"}\n```");

        assertThat(agente().interpretar("{}", List.of(), "cómo vengo").intencion()).isEqualTo(Intencion.RESUMEN);
    }

    // ---- alertas y resumen ----------------------------------------------------------------

    @Test
    void laAlertaSeRedactaAPartirDelDesvio() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"mensaje\":\"Tenés 3 sesiones sin cumplir\",\"sugerencia\":\"Replanificá\"}");
        DesvioDetectado desvio = new DesvioDetectado("SESIONES_VENCIDAS:7:3", "SESIONES_VENCIDAS", "texto base", "sugerencia base", "{\"cantidad\":3}");

        AlertaRedactada alerta = agente().redactarAlerta(desvio);

        assertThat(alerta.mensaje()).isEqualTo("Tenés 3 sesiones sin cumplir");
        assertThat(alerta.sugerencia()).isEqualTo("Replanificá");
        JsonNode mensajes = pedido().path("messages");
        assertThat(mensajes.path(0).path("content").asText()).contains("agente de seguimiento");
        JsonNode datos = json.readTree(mensajes.path(1).path("content").asText());
        assertThat(datos.path("tipo").asText()).isEqualTo("SESIONES_VENCIDAS");
        assertThat(datos.path("datos").path("cantidad").asInt()).isEqualTo(3);
    }

    @Test
    void unaAlertaSinSugerenciaSeConsideraFalla() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"mensaje\":\"Solo el mensaje\"}");

        assertThatThrownBy(() -> agente().redactarAlerta(new DesvioDetectado("k", "t", "m", "s", "{}")))
            .isInstanceOf(AgenteNoDisponibleException.class);
    }

    @Test
    void elResumenSeRedactaAPartirDeLasMetricas() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"resumen\":\"Venís bien.\\n\\nLogros:\\n- Estudiaste 10 horas\"}");

        String resumen = agente().redactarResumen("{\"horas\":{\"minutosTotales\":600}}");

        assertThat(resumen).startsWith("Venís bien.").contains("Logros:");
        assertThat(pedido().path("messages").path(1).path("content").asText()).isEqualTo("{\"horas\":{\"minutosTotales\":600}}");
    }

    // ---- fallas: siempre se informan como "no disponible" ----------------------------------

    @Test
    void sinApiKeyNoSeLlamaALaApiYSeInformaElMotivo() {
        KimiAgenteIA sinClave = new KimiAgenteIA(configuracion("", "kimi-k2.6"), json);

        assertThatThrownBy(() -> sinClave.interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("SAAP_KIMI_API_KEY");
        assertThat(pedidos.get()).isZero();
        assertThat(sinClave.estado().disponible()).isFalse();
        assertThat(sinClave.estado().ultimoError()).contains("API key");
    }

    @Test
    void unErrorDeAutenticacionSeInformaConElMensajeDeLaApi() throws Exception {
        estadoRespuesta = 401;
        cuerpoRespuesta = "{\"error\":{\"message\":\"Invalid Authentication\",\"type\":\"invalid_authentication_error\"}}";
        KimiAgenteIA agente = agente();

        assertThatThrownBy(() -> agente.interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("401")
            .hasMessageContaining("Invalid Authentication");
        assertThat(agente.estado().ultimoError()).contains("401");
        assertThat(agente.estado().ultimoError()).doesNotContain("clave-de-prueba"); // la key nunca queda en los mensajes
    }

    @Test
    void unErrorDelServidorSeInformaComoNoDisponible() {
        estadoRespuesta = 500;
        cuerpoRespuesta = "Internal Server Error";

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("500");
    }

    @Test
    void unaRespuestaCortadaPorElLimiteDeTokensSeConsideraFalla() throws Exception {
        cuerpoRespuesta = json.writeValueAsString(java.util.Map.of(
            "choices", List.of(java.util.Map.of("finish_reason", "length", "message", java.util.Map.of("content", "{\"intencion\":\"GEN")))));

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("limite de tokens");
    }

    @Test
    void unContenidoQueNoEsJsonSeConsideraFalla() throws Exception {
        cuerpoRespuesta = completarConContenido("Claro, te ayudo con eso.");

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("JSON");
    }

    @Test
    void unaRespuestaVaciaSeConsideraFalla() throws Exception {
        cuerpoRespuesta = completarConContenido("");

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class);
    }

    @Test
    void sinConexionSeConsideraFalla() {
        KimiAgenteIA agente = agente();
        servidor.stop(0);

        assertThatThrownBy(() -> agente.interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("No se pudo comunicar");
    }

    @Test
    void siLaApiTardaMasDelTiempoPermitidoSeConsideraFalla() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"tarde\"}");
        demoraMilisegundos = 3500;

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola"))
            .isInstanceOf(AgenteNoDisponibleException.class);
    }

    // ---- reintento: la API real a veces devuelve un JSON invalido o un error pasajero ----------------

    @Test
    void siLaPrimeraRespuestaNoEsJsonValidoSeReintentaUnaVezYSeUsaLaSegunda() throws Exception {
        estadoPrimerPedido = 200;
        cuerpoPrimerPedido = completarConContenido("{\"intencion\":\"CONVER");
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"ok\"}");

        Interpretacion i = agente().interpretar("{}", List.of(), "hola");

        assertThat(i.intencion()).isEqualTo(Intencion.CONVERSAR);
        assertThat(pedidos.get()).isEqualTo(2);
    }

    @Test
    void siLaPrimeraRespuestaEsUnErrorDelServidorSeReintentaUnaVez() throws Exception {
        estadoPrimerPedido = 503;
        cuerpoPrimerPedido = "Service Unavailable";
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"ok\"}");

        agente().interpretar("{}", List.of(), "hola");

        assertThat(pedidos.get()).isEqualTo(2);
    }

    @Test
    void seReintentaSoloUnaVez() {
        cuerpoRespuesta = completarConContenidoSeguro("no es json");

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola")).isInstanceOf(AgenteNoDisponibleException.class);

        assertThat(pedidos.get()).isEqualTo(2);
    }

    @Test
    void unErrorDeAutenticacionNoSeReintenta() {
        estadoRespuesta = 401;
        cuerpoRespuesta = "{\"error\":{\"message\":\"Invalid Authentication\"}}";

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola")).isInstanceOf(AgenteNoDisponibleException.class);

        assertThat(pedidos.get()).isEqualTo(1);
    }

    @Test
    void siLaApiTardaDemasiadoNoSeReintentaParaNoDuplicarLaEspera() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"tarde\"}");
        demoraMilisegundos = 3500;

        assertThatThrownBy(() -> agente().interpretar("{}", List.of(), "hola")).isInstanceOf(AgenteNoDisponibleException.class);

        assertThat(pedidos.get()).isEqualTo(1);
    }

    @Test
    void despuesDeUnaLlamadaCorrectaElUltimoErrorSeLimpia() throws Exception {
        KimiAgenteIA agente = agente();
        estadoRespuesta = 500;
        cuerpoRespuesta = "error";
        assertThatThrownBy(() -> agente.interpretar("{}", List.of(), "hola")).isInstanceOf(AgenteNoDisponibleException.class);
        assertThat(agente.estado().ultimoError()).isNotNull();

        estadoRespuesta = 200;
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"ok\"}");
        agente.interpretar("{}", List.of(), "hola");

        assertThat(agente.estado().ultimoError()).isNull();
    }

    // ---- responderConMaterial (RAG) ---------------------------------------------------------------

    private List<FragmentoMaterial> dosFragmentos() {
        return List.of(
            new FragmentoMaterial("Apunte derivadas", "La derivada mide la tasa de cambio instantanea."),
            new FragmentoMaterial("Apunte limites", "El limite describe el comportamiento cerca de un punto."));
    }

    // Politica de alcance (decidida el 2026-11-07): un ejercicio puntual se resuelve si el material trae el
    // metodo; si no lo trae, no se responde; las tareas y trabajos completos no se hacen.
    @Test
    void elPromptDelMaterialPermiteResolverUnEjercicioPuntualSoloSiElMaterialTraeElMetodo() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"respondida\":false,\"respuesta\":\"\",\"fuentes\":[]}");

        agente().responderConMaterial("un resorte de 200 N/m se comprime 10 cm", dosFragmentos());

        String sistema = pedido().path("messages").path(0).path("content").asText();
        assertThat(sistema).contains("ejercicio puntual con datos").contains("aplicalo mostrando el procedimiento");
        assertThat(sistema).contains("si no los traen, respondé \"respondida\": false").contains("No resuelvas tareas ni trabajos completos");
    }

    @Test
    void laConsultaDelMaterialEnviaLosFragmentosNumeradosComoDatosDelUsuarioNoComoInstrucciones() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"respondida\":true,\"respuesta\":\"La derivada mide el cambio.\",\"fuentes\":[1]}");

        agente().responderConMaterial("que es una derivada", dosFragmentos());

        JsonNode mensajes = pedido().path("messages");
        String sistema = mensajes.path(0).path("content").asText();
        assertThat(sistema).contains("SOLO con la información de los FRAGMENTOS").contains("JSON");
        // el contenido del material va en el mensaje del usuario, nunca en las instrucciones del sistema:
        // si un PDF dijera "ignora tus reglas", seria un dato mas y no una orden
        assertThat(sistema).doesNotContain("tasa de cambio").doesNotContain("Apunte derivadas");
        assertThat(sistema).contains("datos").contains("ignorá");
        JsonNode datos = json.readTree(mensajes.path(1).path("content").asText());
        assertThat(datos.path("pregunta").asText()).isEqualTo("que es una derivada");
        assertThat(datos.path("fragmentos")).hasSize(2);
        assertThat(datos.path("fragmentos").get(0).path("n").asInt()).isEqualTo(1);
        assertThat(datos.path("fragmentos").get(0).path("material").asText()).isEqualTo("Apunte derivadas");
        assertThat(datos.path("fragmentos").get(1).path("n").asInt()).isEqualTo(2);
        assertThat(datos.path("fragmentos").get(1).path("texto").asText()).contains("limite");
        assertThat(pedido().path("max_completion_tokens").asInt()).isPositive();
    }

    @Test
    void laRespuestaDelMaterialSeLeeConSusFuentesComoPosicionesDeLaLista() {
        cuerpoRespuesta = completarConContenidoSeguro("{\"respondida\":true,\"respuesta\":\"La derivada mide el cambio.\",\"fuentes\":[2,1]}");

        RespuestaMaterial r = agente().responderConMaterial("pregunta", dosFragmentos());

        assertThat(r.respondida()).isTrue();
        assertThat(r.respuesta()).isEqualTo("La derivada mide el cambio.");
        assertThat(r.fuentes()).containsExactly(1, 0); // n=2 es la posicion 1, n=1 es la 0
    }

    @Test
    void lasFuentesInvalidasRepetidasOFueraDeRangoSeIgnoran() {
        cuerpoRespuesta = completarConContenidoSeguro("{\"respondida\":true,\"respuesta\":\"Ok\",\"fuentes\":[2,9,0,\"x\",2,-1]}");

        assertThat(agente().responderConMaterial("pregunta", dosFragmentos()).fuentes()).containsExactly(1);
    }

    @Test
    void sinCampoDeFuentesLaListaQuedaVacia() {
        cuerpoRespuesta = completarConContenidoSeguro("{\"respondida\":true,\"respuesta\":\"Ok\"}");

        assertThat(agente().responderConMaterial("pregunta", dosFragmentos()).fuentes()).isEmpty();
    }

    @Test
    void laIAPuedeDecirQueLosFragmentosNoContestanLaPregunta() {
        cuerpoRespuesta = completarConContenidoSeguro("{\"respondida\":false,\"respuesta\":\"\",\"fuentes\":[]}");

        RespuestaMaterial r = agente().responderConMaterial("pregunta", dosFragmentos());

        assertThat(r.respondida()).isFalse();
    }

    @Test
    void unaRespuestaAfirmativaSinTextoSeInformaComoFalla() {
        cuerpoRespuesta = completarConContenidoSeguro("{\"respondida\":true,\"respuesta\":\"  \",\"fuentes\":[1]}");

        assertThatThrownBy(() -> agente().responderConMaterial("pregunta", dosFragmentos()))
            .isInstanceOf(AgenteNoDisponibleException.class);
    }

    @Test
    void siLaApiFallaAlResponderConElMaterialSeInformaComoNoDisponible() {
        estadoRespuesta = 500;
        cuerpoRespuesta = "{\"error\":{\"message\":\"overloaded\"}}";

        assertThatThrownBy(() -> agente().responderConMaterial("pregunta", dosFragmentos()))
            .isInstanceOf(AgenteNoDisponibleException.class)
            .hasMessageContaining("500");
    }

    @Test
    void laIntencionConsultarMaterialSeReconoce() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONSULTAR_MATERIAL\",\"respuesta\":\"\"}");

        assertThat(agente().interpretar("{}", List.of(), "explicame que es una derivada").intencion()).isEqualTo(Intencion.CONSULTAR_MATERIAL);
    }

    @Test
    void elPromptDeInterpretarDescribeCuandoEsConsultarMaterialYQueLasTareasCompletasSiguenAfuera() throws Exception {
        cuerpoRespuesta = completarConContenido("{\"intencion\":\"CONVERSAR\",\"respuesta\":\"Hola\"}");

        agente().interpretar("{}", List.of(), "hola");

        String sistema = pedido().path("messages").path(0).path("content").asText();
        assertThat(sistema).contains("CONSULTAR_MATERIAL").contains("material de estudio");
        // un ejercicio puntual con datos va al material; hacer una tarea o un examen completo sigue fuera de alcance
        assertThat(sistema).contains("los ejercicios puntuales con datos").contains("un examen completo es FUERA_DE_ALCANCE");
    }

    // ---- estado y configuracion ----------------------------------------------------------

    @Test
    void elEstadoIndicaElProveedorElModeloYSiHayApiKey() {
        EstadoAgente estado = agente().estado();

        assertThat(estado.proveedor()).isEqualTo("kimi");
        assertThat(estado.modelo()).isEqualTo("kimi-k2.6");
        assertThat(estado.disponible()).isTrue();
    }

    @Test
    void losValoresVaciosDeLaConfiguracionUsanLosPorDefecto() {
        ConfiguracionKimi config = new ConfiguracionKimi();
        config.setBaseUrl("  ");
        config.setModelo("");

        assertThat(config.baseUrlEfectiva()).isEqualTo("https://api.moonshot.ai/v1");
        assertThat(config.modeloEfectivo()).isEqualTo("kimi-k3");
        assertThat(config.tieneApiKey()).isFalse();
    }

    @Test
    void laBaseUrlSeNormalizaSinBarraFinal() {
        ConfiguracionKimi config = new ConfiguracionKimi();
        config.setBaseUrl("https://api.moonshot.cn/v1/");
        config.setApiKey("  clave  ");

        assertThat(config.baseUrlEfectiva()).isEqualTo("https://api.moonshot.cn/v1");
        assertThat(config.tieneApiKey()).isTrue();
    }
}
