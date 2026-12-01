package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

// El proveedor simulado reemplaza a OpenAI en los tests y en los ensayos sin API key.
class EmbeddingsSimuladoTest {

    private final EmbeddingsSimulado proveedor = new EmbeddingsSimulado();

    private double similitud(String a, String b) {
        List<float[]> vectores = proveedor.generar(List.of(a, b));
        return SimilitudCoseno.calcular(vectores.get(0), vectores.get(1));
    }

    @Test
    void devuelveUnVectorPorTextoYEnElMismoOrden() {
        List<float[]> vectores = proveedor.generar(List.of("uno", "dos", "tres"));

        assertThat(vectores).hasSize(3).allMatch(v -> v.length == EmbeddingsSimulado.DIMENSIONES);
        assertThat(vectores.get(0)).isNotEqualTo(vectores.get(1));
    }

    @Test
    void esDeterministicoElMismoTextoDaElMismoVector() {
        float[] a = proveedor.generar(List.of("la derivada mide el cambio")).get(0);
        float[] b = proveedor.generar(List.of("la derivada mide el cambio")).get(0);

        assertThat(a).containsExactly(b);
    }

    @Test
    void ignoraMayusculasYAcentos() {
        assertThat(similitud("Derivación de Funciones", "derivacion de funciones")).isGreaterThan(0.999);
    }

    @Test
    void dosTextosDelMismoTemaSeParecenMasQueDosDeTemasDistintos() {
        double mismoTema = similitud("la derivada de una funcion mide la tasa de cambio", "calcular la derivada de la funcion");
        double otroTema = similitud("la derivada de una funcion mide la tasa de cambio", "receta de pasta frola con dulce de membrillo");

        assertThat(mismoTema).isGreaterThan(0.3);
        assertThat(otroTema).isLessThan(0.1);
        assertThat(mismoTema).isGreaterThan(otroTema);
    }

    @Test
    void elVectorEstaNormalizado() {
        float[] v = proveedor.generar(List.of("matrices y determinantes")).get(0);

        double norma = 0;
        for (float x : v) {
            norma += x * x;
        }
        assertThat(Math.sqrt(norma)).isBetween(0.999, 1.001);
    }

    @Test
    void unTextoSinPalabrasUtilesDaUnVectorNuloSinFallar() {
        float[] v = proveedor.generar(List.of("?? !!")).get(0);

        assertThat(v).hasSize(EmbeddingsSimulado.DIMENSIONES).containsOnly(0f);
    }

    @Test
    void elNombreDelModeloIndicaQueEsSimulado() {
        assertThat(proveedor.modelo()).startsWith("simulado");
    }
}
