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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// Tests del cliente de Qdrant contra un servidor HTTP local que imita su API REST. Nunca se usa
// el Qdrant real: se comprueba la forma de cada pedido (coleccion, indices, filtro por usuario,
// umbral) y que toda falla se informe como "corpus no disponible".
class QdrantAlmacenVectorialTest {

    private final ObjectMapper json = new ObjectMapper();

    private HttpServer servidor;
    // Cada pedido recibido: "METODO ruta" y su cuerpo.
    private final List<String> rutas = Collections.synchronizedList(new ArrayList<>());
    private final List<JsonNode> cuerpos = Collections.synchronizedList(new ArrayList<>());
    private final AtomicBoolean existeLaColeccion = new AtomicBoolean(false);
    private volatile int estadoFijo = 0;                 // si es distinto de 0, todo responde ese estado
    private volatile String respuestaBusqueda = "{\"result\":[]}";
    private volatile String respuestaConteo = "{\"result\":{\"count\":0}}";

    @BeforeEach
    void levantarServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        servidor.createContext("/", intercambio -> {
            String metodo = intercambio.getRequestMethod();
            String ruta = intercambio.getRequestURI().getPath()
                + (intercambio.getRequestURI().getQuery() == null ? "" : "?" + intercambio.getRequestURI().getQuery());
            String cuerpo = new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            rutas.add(metodo + " " + ruta);
            cuerpos.add(cuerpo.isBlank() ? json.createObjectNode() : json.readTree(cuerpo));

            int estado = 200;
            String respuesta = "{\"result\":true,\"status\":\"ok\"}";
            if (estadoFijo != 0) {
                estado = estadoFijo;
                respuesta = "{\"status\":{\"error\":\"fallo simulado\"}}";
            } else if (metodo.equals("GET") && ruta.equals("/collections/saap_corpus")) {
                estado = existeLaColeccion.get() ? 200 : 404;
            } else if (metodo.equals("PUT") && ruta.equals("/collections/saap_corpus")) {
                existeLaColeccion.set(true);
            } else if (ruta.startsWith("/collections/saap_corpus/points/search")) {
                respuesta = respuestaBusqueda;
            } else if (ruta.startsWith("/collections/saap_corpus/points/count")) {
                respuesta = respuestaConteo;
            }
            byte[] bytes = respuesta.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json");
            intercambio.sendResponseHeaders(estado, bytes.length);
            intercambio.getResponseBody().write(bytes);
            intercambio.close();
        });
        servidor.start();
    }

    @AfterEach
    void apagarServidor() {
        servidor.stop(0);
    }

    private QdrantAlmacenVectorial almacen() {
        ConfiguracionQdrant config = new ConfiguracionQdrant();
        config.setUrl("http://localhost:" + servidor.getAddress().getPort());
        config.setColeccion("saap_corpus");
        config.setDimensiones(3);
        config.setTimeoutConexionSegundos(1);
        config.setTimeoutLecturaSegundos(2);
        return new QdrantAlmacenVectorial(config, json);
    }

    private Fragmento fragmento(int orden) {
        return new Fragmento(7, 10, null, "mat1", "Apunte", orden, "texto " + orden, new float[]{1, 0, 0}, "modelo-3");
    }

    private JsonNode ultimoCuerpoDe(String parteDeLaRuta) {
        for (int i = rutas.size() - 1; i >= 0; i--) {
            if (rutas.get(i).contains(parteDeLaRuta)) {
                return cuerpos.get(i);
            }
        }
        throw new AssertionError("No hubo pedidos a " + parteDeLaRuta + ": " + rutas);
    }

    // ---- coleccion -----------------------------------------------------------------------------

    @Test
    void alArrancarCreaLaColeccionConSusIndicesSiNoExiste() {
        almacen().prepararAlArrancar();

        assertThat(rutas).contains("GET /collections/saap_corpus", "PUT /collections/saap_corpus");
        JsonNode creacion = cuerpos.get(rutas.indexOf("PUT /collections/saap_corpus"));
        assertThat(creacion.path("vectors").path("size").asInt()).isEqualTo(3);
        assertThat(creacion.path("vectors").path("distance").asText()).isEqualTo("Cosine");
        assertThat(rutas).filteredOn(r -> r.startsWith("PUT /collections/saap_corpus/index")).hasSize(3);
        List<String> campos = cuerpos.stream().filter(c -> c.has("field_name")).map(c -> c.path("field_name").asText()).toList();
        assertThat(campos).contains("usuario_id", "material_id");
    }

    @Test
    void siLaColeccionYaExisteNoLaVuelveACrear() {
        existeLaColeccion.set(true);

        almacen().prepararAlArrancar();

        assertThat(rutas).containsExactly("GET /collections/saap_corpus");
    }

    @Test
    void siQdrantNoEstaLevantadoElArranqueNoFalla() {
        servidor.stop(0);

        almacen().prepararAlArrancar(); // no lanza excepcion: solo avisa en el log
    }

    @Test
    void laColeccionSeConfirmaUnaSolaVez() {
        QdrantAlmacenVectorial almacen = almacen();

        almacen.contarDeUsuario(7);
        almacen.contarDeUsuario(7);

        assertThat(rutas).filteredOn(r -> r.equals("GET /collections/saap_corpus")).hasSize(1);
    }

    // ---- guardar -------------------------------------------------------------------------------

    @Test
    void guardaCadaFragmentoComoUnPuntoConSuPayload() {
        almacen().guardar(List.of(fragmento(0), fragmento(1)));

        assertThat(rutas).anyMatch(r -> r.startsWith("PUT /collections/saap_corpus/points?wait=true"));
        JsonNode puntos = ultimoCuerpoDe("/points?wait=true").path("points");
        assertThat(puntos).hasSize(2);
        JsonNode primero = puntos.get(0);
        assertThat(primero.path("id").asText()).isEqualTo(QdrantAlmacenVectorial.idDelPunto("mat1", 0));
        assertThat(primero.path("vector")).hasSize(3);
        JsonNode datos = primero.path("payload");
        assertThat(datos.path("usuario_id").asInt()).isEqualTo(7);
        assertThat(datos.path("materia_id").asInt()).isEqualTo(10);
        assertThat(datos.path("unidad_id").isNull()).isTrue();
        assertThat(datos.path("material_id").asText()).isEqualTo("mat1");
        assertThat(datos.path("titulo").asText()).isEqualTo("Apunte");
        assertThat(datos.path("orden").asInt()).isZero();
        assertThat(datos.path("texto").asText()).isEqualTo("texto 0");
        assertThat(datos.path("modelo").asText()).isEqualTo("modelo-3");
    }

    @Test
    void elIdDelPuntoEsEstableParaElMismoMaterialYOrden() {
        assertThat(QdrantAlmacenVectorial.idDelPunto("mat1", 3)).isEqualTo(QdrantAlmacenVectorial.idDelPunto("mat1", 3));
        assertThat(QdrantAlmacenVectorial.idDelPunto("mat1", 3)).isNotEqualTo(QdrantAlmacenVectorial.idDelPunto("mat1", 4));
        assertThat(QdrantAlmacenVectorial.idDelPunto("mat1", 3)).isNotEqualTo(QdrantAlmacenVectorial.idDelPunto("mat2", 3));
    }

    @Test
    void conMuchosFragmentosLosGuardaEnVariosPedidos() {
        List<Fragmento> muchos = new ArrayList<>();
        for (int i = 0; i < QdrantAlmacenVectorial.PUNTOS_POR_PEDIDO + 1; i++) {
            muchos.add(fragmento(i));
        }

        almacen().guardar(muchos);

        assertThat(rutas).filteredOn(r -> r.startsWith("PUT /collections/saap_corpus/points")).hasSize(2);
    }

    @Test
    void guardarUnaListaVaciaNoLlamaANadie() {
        almacen().guardar(List.of());

        assertThat(rutas).isEmpty();
    }

    // ---- buscar --------------------------------------------------------------------------------

    @Test
    void laBusquedaSiempreFiltraPorUsuarioYModeloYPideElUmbral() {
        almacen().buscar(7, null, new float[]{1, 0, 0}, "modelo-3", 5, 0.30);

        JsonNode pedido = ultimoCuerpoDe("/points/search");
        assertThat(pedido.path("limit").asInt()).isEqualTo(5);
        assertThat(pedido.path("score_threshold").asDouble()).isEqualTo(0.30);
        assertThat(pedido.path("with_payload").asBoolean()).isTrue();
        JsonNode condiciones = pedido.path("filter").path("must");
        assertThat(condiciones).hasSize(2);
        assertThat(condiciones.toString()).contains("\"key\":\"usuario_id\"", "\"value\":7", "\"key\":\"modelo\"");
    }

    @Test
    void conMateriaAgregaEseFiltro() {
        almacen().buscar(7, 10, new float[]{1, 0, 0}, "modelo-3", 5, 0.30);

        JsonNode condiciones = ultimoCuerpoDe("/points/search").path("filter").path("must");
        assertThat(condiciones).hasSize(3);
        assertThat(condiciones.toString()).contains("\"key\":\"materia_id\"");
    }

    @Test
    void leeLosResultadosDeQdrant() {
        respuestaBusqueda = "{\"result\":["
            + "{\"id\":\"a\",\"score\":0.82,\"payload\":{\"usuario_id\":7,\"materia_id\":10,\"unidad_id\":3,\"material_id\":\"mat1\",\"titulo\":\"Apunte\",\"orden\":2,\"texto\":\"la derivada\"}},"
            + "{\"id\":\"b\",\"score\":0.41,\"payload\":{\"usuario_id\":7,\"materia_id\":10,\"unidad_id\":null,\"material_id\":\"mat2\",\"titulo\":\"Otro\",\"orden\":0,\"texto\":\"el limite\"}}"
            + "]}";

        List<FragmentoEncontrado> r = almacen().buscar(7, null, new float[]{1, 0, 0}, "modelo-3", 5, 0.30);

        assertThat(r).hasSize(2);
        assertThat(r.get(0)).isEqualTo(new FragmentoEncontrado("mat1", "Apunte", 10, 3, 2, "la derivada", 0.82));
        assertThat(r.get(1).unidadId()).isNull();
        assertThat(r.get(1).similitud()).isEqualTo(0.41);
    }

    // ---- borrar y contar -------------------------------------------------------------------------

    @Test
    void borrarDeMaterialFiltraPorUsuarioYMaterial() {
        almacen().borrarDeMaterial(7, "mat1");

        assertThat(rutas).anyMatch(r -> r.startsWith("POST /collections/saap_corpus/points/delete"));
        String filtro = ultimoCuerpoDe("/points/delete").path("filter").toString();
        assertThat(filtro).contains("\"key\":\"usuario_id\"", "\"value\":7", "\"key\":\"material_id\"", "\"value\":\"mat1\"");
    }

    @Test
    void cuentaLosFragmentosDeUnMaterialYDeUnUsuario() {
        respuestaConteo = "{\"result\":{\"count\":4}}";
        QdrantAlmacenVectorial almacen = almacen();

        assertThat(almacen.contarDeMaterial(7, "mat1")).isEqualTo(4);
        assertThat(ultimoCuerpoDe("/points/count").path("filter").toString()).contains("\"key\":\"material_id\"");
        assertThat(almacen.contarDeUsuario(7)).isEqualTo(4);
        JsonNode filtroUsuario = ultimoCuerpoDe("/points/count").path("filter").path("must");
        assertThat(filtroUsuario).hasSize(1);
        assertThat(filtroUsuario.toString()).contains("\"key\":\"usuario_id\"");
        assertThat(ultimoCuerpoDe("/points/count").path("exact").asBoolean()).isTrue();
    }

    // ---- fallas --------------------------------------------------------------------------------

    @Test
    void unaRespuestaDeErrorSeInformaComoCorpusNoDisponible() {
        estadoFijo = 500;
        QdrantAlmacenVectorial almacen = almacen();

        assertThatThrownBy(() -> almacen.contarDeUsuario(7)).isInstanceOf(CorpusNoDisponibleException.class)
            .hasMessageContaining("500");
        assertThatThrownBy(() -> almacen.guardar(List.of(fragmento(0)))).isInstanceOf(CorpusNoDisponibleException.class);
        assertThatThrownBy(() -> almacen.buscar(7, null, new float[]{1, 0, 0}, "m", 5, 0.3)).isInstanceOf(CorpusNoDisponibleException.class);
        assertThatThrownBy(() -> almacen.borrarDeMaterial(7, "x")).isInstanceOf(CorpusNoDisponibleException.class);
    }

    @Test
    void sinConexionSeInformaComoCorpusNoDisponible() {
        QdrantAlmacenVectorial almacen = almacen();
        servidor.stop(0);

        assertThatThrownBy(() -> almacen.contarDeUsuario(7)).isInstanceOf(CorpusNoDisponibleException.class)
            .hasMessageContaining("Qdrant");
    }

    @Test
    void unaRespuestaQueNoEsJsonSeInformaComoCorpusNoDisponible() {
        existeLaColeccion.set(true);
        respuestaConteo = "esto no es json";

        assertThatThrownBy(() -> almacen().contarDeUsuario(7)).isInstanceOf(CorpusNoDisponibleException.class);
    }

    @Test
    void disponibleReflejaSiQdrantResponde() {
        QdrantAlmacenVectorial almacen = almacen();
        assertThat(almacen.disponible()).isTrue();

        servidor.stop(0);

        assertThat(almacen.disponible()).isFalse();
    }
}
