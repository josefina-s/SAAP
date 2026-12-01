package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Tests del cliente de embeddings contra un servidor HTTP local que imita la API de OpenAI.
// No se llama a la API real: se comprueba la forma del pedido y que toda falla se informe
// como "embeddings no disponibles".
class OpenAiEmbeddingsTest {

    private final ObjectMapper json = new ObjectMapper();

    private HttpServer servidor;
    private final AtomicReference<String> cuerpoRecibido = new AtomicReference<>();
    private final AtomicReference<String> autorizacionRecibida = new AtomicReference<>();
    private final AtomicReference<String> rutaRecibida = new AtomicReference<>();
    private final List<JsonNode> pedidosRecibidos = new ArrayList<>();
    private final AtomicInteger pedidos = new AtomicInteger();

    // Lo que responde el servidor falso. Si cuerpoRespuesta es null, arma una respuesta valida
    // con un vector [indice, 0, 0...] por cada texto, en orden INVERSO (para probar el orden).
    private volatile int estadoRespuesta = 200;
    private volatile String cuerpoRespuesta = null;
    private volatile long demoraMilisegundos = 0;

    @BeforeEach
    void levantarServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        servidor.createContext("/v1/embeddings", intercambio -> {
            pedidos.incrementAndGet();
            rutaRecibida.set(intercambio.getRequestURI().getPath());
            autorizacionRecibida.set(intercambio.getRequestHeaders().getFirst("Authorization"));
            String cuerpo = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            cuerpoRecibido.set(cuerpo);
            synchronized (pedidosRecibidos) {
                pedidosRecibidos.add(json.readTree(cuerpo));
            }
            if (demoraMilisegundos > 0) {
                try {
                    Thread.sleep(demoraMilisegundos);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            String respuesta = cuerpoRespuesta != null ? cuerpoRespuesta : respuestaValida(json.readTree(cuerpo));
            byte[] bytes = respuesta.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json");
            intercambio.sendResponseHeaders(estadoRespuesta, bytes.length);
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

    private String respuestaValida(JsonNode pedido) {
        int cantidad = pedido.path("input").size();
        int dimensiones = pedido.path("dimensions").asInt(3);
        StringBuilder data = new StringBuilder();
        for (int i = cantidad - 1; i >= 0; i--) { // en orden inverso a proposito
            StringBuilder vector = new StringBuilder();
            for (int d = 0; d < dimensiones; d++) {
                vector.append(d == 0 ? i + 1 : 0).append(d < dimensiones - 1 ? "," : "");
            }
            data.append("{\"object\":\"embedding\",\"index\":").append(i).append(",\"embedding\":[").append(vector).append("]}");
            if (i > 0) {
                data.append(",");
            }
        }
        return "{\"object\":\"list\",\"data\":[" + data + "],\"model\":\"text-embedding-3-small\",\"usage\":{\"prompt_tokens\":5,\"total_tokens\":5}}";
    }

    private ConfiguracionOpenAi configuracion(String apiKey) {
        ConfiguracionOpenAi config = new ConfiguracionOpenAi();
        config.setApiKey(apiKey);
        config.setBaseUrl("http://localhost:" + servidor.getAddress().getPort() + "/v1");
        config.setDimensiones(4);
        config.setTimeoutConexionSegundos(2);
        config.setTimeoutLecturaSegundos(2);
        return config;
    }

    private OpenAiEmbeddings proveedor() {
        return new OpenAiEmbeddings(configuracion("clave-de-prueba"), json);
    }

    // ---- el pedido --------------------------------------------------------

    @Test
    void elPedidoTieneLaFormaQueIndicaLaDocumentacionDeOpenAi() throws Exception {
        proveedor().generar(List.of("hola", "chau"));

        assertThat(rutaRecibida.get()).isEqualTo("/v1/embeddings");
        assertThat(autorizacionRecibida.get()).isEqualTo("Bearer clave-de-prueba");
        JsonNode cuerpo = json.readTree(cuerpoRecibido.get());
        assertThat(cuerpo.path("model").asText()).isEqualTo("text-embedding-3-small");
        assertThat(cuerpo.path("dimensions").asInt()).isEqualTo(4);
        assertThat(cuerpo.path("encoding_format").asText()).isEqualTo("float");
        assertThat(cuerpo.path("input")).hasSize(2);
        assertThat(cuerpo.path("input").get(0).asText()).isEqualTo("hola");
    }

    @Test
    void devuelveLosVectoresEnElOrdenDeLosTextosAunqueLaRespuestaVengaDesordenada() {
        List<float[]> vectores = proveedor().generar(List.of("primero", "segundo", "tercero"));

        assertThat(vectores).hasSize(3);
        assertThat(vectores.get(0)[0]).isEqualTo(1f);
        assertThat(vectores.get(1)[0]).isEqualTo(2f);
        assertThat(vectores.get(2)[0]).isEqualTo(3f);
        assertThat(vectores.get(0)).hasSize(4);
    }

    @Test
    void unaListaVaciaNoLlamaALaApi() {
        assertThat(proveedor().generar(List.of())).isEmpty();
        assertThat(pedidos.get()).isZero();
    }

    @Test
    void muchosTextosSeEnvianEnVariosPedidosChicos() {
        List<String> textos = new ArrayList<>();
        for (int i = 0; i < OpenAiEmbeddings.TEXTOS_POR_PEDIDO * 2 + 1; i++) {
            textos.add("texto " + i);
        }

        List<float[]> vectores = proveedor().generar(textos);

        assertThat(pedidos.get()).isEqualTo(3);
        assertThat(vectores).hasSize(textos.size());
    }

    @Test
    void elNombreDelModeloIncluyeLasDimensionesParaNoMezclarVectores() {
        assertThat(proveedor().modelo()).isEqualTo("text-embedding-3-small-4");
    }

    // ---- fallas -------------------------------------------------------------

    @Test
    void sinApiKeyNoSeLlamaYSeInformaQueNoEstaDisponible() {
        OpenAiEmbeddings sinClave = new OpenAiEmbeddings(configuracion(""), json);

        assertThatThrownBy(() -> sinClave.generar(List.of("hola")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class)
            .hasMessageContaining("SAAP_OPENAI_API_KEY");
        assertThat(pedidos.get()).isZero();
    }

    @Test
    void unaRespuestaDeErrorDeLaApiSeInformaConSuMensaje() {
        estadoRespuesta = 401;
        cuerpoRespuesta = "{\"error\":{\"message\":\"Incorrect API key provided\"}}";

        assertThatThrownBy(() -> proveedor().generar(List.of("hola")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class)
            .hasMessageContaining("401")
            .hasMessageContaining("Incorrect API key provided");
    }

    @Test
    void unaRespuestaQueNoEsJsonSeInformaComoFalla() {
        cuerpoRespuesta = "<html>Bad gateway</html>";

        assertThatThrownBy(() -> proveedor().generar(List.of("hola")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class);
    }

    @Test
    void unaRespuestaConMenosVectoresQueTextosSeInformaComoFalla() {
        cuerpoRespuesta = "{\"data\":[{\"index\":0,\"embedding\":[1,0,0,0]}]}";

        assertThatThrownBy(() -> proveedor().generar(List.of("uno", "dos")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class)
            .hasMessageContaining("cantidad");
    }

    @Test
    void unVectorConOtraDimensionSeInformaComoFalla() {
        cuerpoRespuesta = "{\"data\":[{\"index\":0,\"embedding\":[1,0]}]}";

        assertThatThrownBy(() -> proveedor().generar(List.of("uno")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class)
            .hasMessageContaining("dimension");
    }

    @Test
    void siLaApiTardaMasDelTimeoutSeInformaComoFalla() {
        demoraMilisegundos = 3500;

        assertThatThrownBy(() -> proveedor().generar(List.of("hola")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class);
    }

    @Test
    void siNoSePuedeConectarSeInformaComoFalla() {
        ConfiguracionOpenAi config = configuracion("clave");
        config.setBaseUrl("http://localhost:1/v1"); // puerto donde no escucha nadie

        assertThatThrownBy(() -> new OpenAiEmbeddings(config, json).generar(List.of("hola")))
            .isInstanceOf(EmbeddingsNoDisponibleException.class);
    }
}
