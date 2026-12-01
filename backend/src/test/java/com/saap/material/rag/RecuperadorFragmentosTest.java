package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// El recuperador es la "R" de RAG: dada una pregunta, busca los fragmentos del corpus del
// estudiante que mas se le parecen. Se prueba con los embeddings simulados (determinísticos) y el
// almacen vectorial en memoria: sin red y sin Qdrant.
class RecuperadorFragmentosTest {

    private static final Integer USUARIO = 7;
    private static final Integer OTRO_USUARIO = 8;
    private static final Integer ANALISIS = 10;
    private static final Integer ALGEBRA = 20;

    private final EmbeddingsSimulado embeddings = new EmbeddingsSimulado();
    private AlmacenVectorialEnMemoria almacen;
    private ConfiguracionRag config;
    private RecuperadorFragmentos recuperador;

    @BeforeEach
    void preparar() {
        almacen = new AlmacenVectorialEnMemoria();
        config = new ConfiguracionRag();
        config.setFragmentosPorConsulta(3);
        config.setUmbralSimilitud(0.30);
        recuperador = new RecuperadorFragmentos(almacen, embeddings, config);
    }

    private Fragmento fragmento(Integer usuario, Integer materiaId, String materialId, int orden, String texto) {
        float[] vector = embeddings.generar(List.of(texto)).get(0);
        return new Fragmento(usuario, materiaId, null, materialId, "Apunte " + materialId, orden, texto, vector, embeddings.modelo());
    }

    private void guardar(Fragmento... fragmentos) {
        almacen.guardar(List.of(fragmentos));
    }

    @Test
    void devuelveLosFragmentosMasParecidosOrdenadosDeMayorAMenor() {
        Fragmento derivadas = fragmento(USUARIO, ANALISIS, "m1", 0, "la derivada de una funcion mide la tasa de cambio instantanea");
        Fragmento limites = fragmento(USUARIO, ANALISIS, "m1", 1, "el limite de una funcion describe su comportamiento cerca de un punto");
        Fragmento receta = fragmento(USUARIO, ANALISIS, "m2", 0, "mezclar harina manteca y azucar para la masa");
        guardar(receta, limites, derivadas);

        List<FragmentoEncontrado> encontrados = recuperador.buscar(USUARIO, null, "que es la derivada de una funcion");

        assertThat(encontrados).extracting(FragmentoEncontrado::texto).first().isEqualTo(derivadas.getTexto());
        assertThat(encontrados).extracting(FragmentoEncontrado::texto).doesNotContain(receta.getTexto());
        assertThat(encontrados).isSortedAccordingTo((a, b) -> Double.compare(b.similitud(), a.similitud()));
    }

    @Test
    void sinFragmentosParecidosDevuelveUnaListaVaciaYNoInventaNada() {
        // una pregunta ajena al material (la receta de pasta frola) no supera el umbral
        guardar(
            fragmento(USUARIO, ANALISIS, "m1", 0, "la derivada de una funcion mide la tasa de cambio instantanea"),
            fragmento(USUARIO, ANALISIS, "m1", 1, "el limite de una funcion describe su comportamiento cerca de un punto"));

        assertThat(recuperador.buscar(USUARIO, null, "decime la receta de la pasta frola con membrillo")).isEmpty();
    }

    @Test
    void conUnCorpusVacioNoEncuentraNada() {
        assertThat(recuperador.buscar(USUARIO, null, "derivada de una funcion")).isEmpty();
    }

    @Test
    void devuelveComoMuchoLaCantidadConfigurada() {
        guardar(
            fragmento(USUARIO, ANALISIS, "m1", 0, "derivada de funcion uno"),
            fragmento(USUARIO, ANALISIS, "m1", 1, "derivada de funcion dos"),
            fragmento(USUARIO, ANALISIS, "m1", 2, "derivada de funcion tres"),
            fragmento(USUARIO, ANALISIS, "m1", 3, "derivada de funcion cuatro"),
            fragmento(USUARIO, ANALISIS, "m1", 4, "derivada de funcion cinco"));

        assertThat(recuperador.buscar(USUARIO, null, "derivada de funcion")).hasSize(3);
    }

    @Test
    void conUnaMateriaSoloBuscaEnElMaterialDeEsaMateria() {
        guardar(
            fragmento(USUARIO, ANALISIS, "m1", 0, "la derivada de una funcion mide la tasa de cambio"),
            fragmento(USUARIO, ALGEBRA, "m2", 0, "la derivada de una funcion en algebra lineal"));

        List<FragmentoEncontrado> encontrados = recuperador.buscar(USUARIO, ANALISIS, "derivada de una funcion");

        assertThat(encontrados).hasSize(1);
        assertThat(encontrados.get(0).materiaId()).isEqualTo(ANALISIS);
    }

    @Test
    void nuncaDevuelveFragmentosDeOtroUsuario() {
        guardar(fragmento(OTRO_USUARIO, ANALISIS, "ajeno", 0, "la derivada de una funcion mide la tasa de cambio"));

        // el material es identico a lo que se pregunta, pero es de otro estudiante
        assertThat(recuperador.buscar(USUARIO, null, "la derivada de una funcion mide la tasa de cambio")).isEmpty();
        assertThat(recuperador.buscar(OTRO_USUARIO, null, "la derivada de una funcion mide la tasa de cambio")).hasSize(1);
    }

    @Test
    void ignoraLosFragmentosIndexadosConOtroModeloDeEmbeddings() {
        almacen.guardar(List.of(new Fragmento(USUARIO, ANALISIS, null, "m1", "Apunte", 0, "derivada de una funcion",
            embeddings.generar(List.of("derivada de una funcion")).get(0), "otro-modelo-512")));

        // los vectores de modelos distintos no se pueden comparar: se ignoran en vez de dar basura
        assertThat(recuperador.buscar(USUARIO, null, "derivada de una funcion")).isEmpty();
    }

    @Test
    void unaPreguntaVaciaNoConsultaNiLaApiNiElCorpus() {
        ProveedorEmbeddings proveedor = mock(ProveedorEmbeddings.class);
        AlmacenVectorial almacenMock = mock(AlmacenVectorial.class);
        RecuperadorFragmentos conMock = new RecuperadorFragmentos(almacenMock, proveedor, config);

        assertThat(conMock.buscar(USUARIO, null, "   ")).isEmpty();
        assertThat(conMock.buscar(USUARIO, null, null)).isEmpty();
        verifyNoInteractions(proveedor, almacenMock);
    }

    @Test
    void siFallanLosEmbeddingsLaFallaLlegaAlLlamador() {
        ProveedorEmbeddings roto = mock(ProveedorEmbeddings.class);
        when(roto.generar(any())).thenThrow(new EmbeddingsNoDisponibleException("sin conexion"));
        RecuperadorFragmentos conRoto = new RecuperadorFragmentos(almacen, roto, config);

        // el agente decide que hacer (avisar que no puede buscar en el material)
        assertThatThrownBy(() -> conRoto.buscar(USUARIO, null, "derivada"))
            .isInstanceOf(EmbeddingsNoDisponibleException.class);
    }

    @Test
    void siElCorpusNoRespondeLaFallaLlegaAlLlamador() {
        AlmacenVectorial roto = mock(AlmacenVectorial.class);
        when(roto.buscar(any(), any(), any(), any(), anyInt(), anyDouble()))
            .thenThrow(new CorpusNoDisponibleException("Qdrant caido"));
        RecuperadorFragmentos conRoto = new RecuperadorFragmentos(roto, embeddings, config);

        assertThatThrownBy(() -> conRoto.buscar(USUARIO, null, "derivada"))
            .isInstanceOf(CorpusNoDisponibleException.class);
    }

    @Test
    void laBusquedaUsaElUmbralYElLimiteDeLaConfiguracion() {
        AlmacenVectorial espia = mock(AlmacenVectorial.class);
        when(espia.buscar(any(), any(), any(), any(), anyInt(), anyDouble())).thenReturn(List.of());
        config.setFragmentosPorConsulta(5);
        config.setUmbralSimilitud(0.30);

        new RecuperadorFragmentos(espia, embeddings, config).buscar(USUARIO, ANALISIS, "derivada");

        verify(espia).buscar(eq(USUARIO), eq(ANALISIS), any(), eq(embeddings.modelo()), eq(5), eq(0.30));
    }

    @Test
    void elResultadoIncluyeDeQueMaterialSalioCadaFragmento() {
        guardar(fragmento(USUARIO, ALGEBRA, "m9", 4, "una matriz es un arreglo rectangular de numeros"));

        FragmentoEncontrado encontrado = recuperador.buscar(USUARIO, null, "que es una matriz").get(0);

        assertThat(encontrado.materialId()).isEqualTo("m9");
        assertThat(encontrado.titulo()).isEqualTo("Apunte m9");
        assertThat(encontrado.materiaId()).isEqualTo(ALGEBRA);
        assertThat(encontrado.orden()).isEqualTo(4);
        assertThat(encontrado.similitud()).isBetween(0.3, 1.0);
    }
}
