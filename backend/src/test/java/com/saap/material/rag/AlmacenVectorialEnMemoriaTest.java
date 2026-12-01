package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// El almacen en memoria hace lo mismo que Qdrant (filtra por usuario, calcula el coseno, aplica
// el umbral): se prueba con vectores de 3 numeros faciles de razonar.
class AlmacenVectorialEnMemoriaTest {

    private static final Integer USUARIO = 1;
    private static final Integer OTRO = 2;
    private static final String MODELO = "modelo-3";

    private AlmacenVectorialEnMemoria almacen;

    @BeforeEach
    void preparar() {
        almacen = new AlmacenVectorialEnMemoria();
    }

    private Fragmento frag(Integer usuario, Integer materia, String material, int orden, float... vector) {
        return new Fragmento(usuario, materia, null, material, "Titulo " + material, orden, "texto " + material + orden, vector, MODELO);
    }

    @Test
    void arrancaVacio() {
        assertThat(almacen.contarDeUsuario(USUARIO)).isZero();
        assertThat(almacen.buscar(USUARIO, null, new float[]{1, 0, 0}, MODELO, 5, 0.3)).isEmpty();
    }

    @Test
    void buscaLosMasParecidosEnOrdenYAplicaElUmbral() {
        almacen.guardar(List.of(
            frag(USUARIO, 1, "a", 0, 1, 0, 0),      // coseno 1,0
            frag(USUARIO, 1, "a", 1, 1, 1, 0),      // coseno ~0,71
            frag(USUARIO, 1, "a", 2, 0, 1, 0)));    // coseno 0 (debajo del umbral)

        List<FragmentoEncontrado> r = almacen.buscar(USUARIO, null, new float[]{1, 0, 0}, MODELO, 5, 0.3);

        assertThat(r).extracting(FragmentoEncontrado::orden).containsExactly(0, 1);
        assertThat(r.get(0).similitud()).isEqualTo(1.0, Offset.offset(1e-6));
    }

    @Test
    void respetaElLimite() {
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 1, 0, 0), frag(USUARIO, 1, "a", 1, 1, 0.1f, 0), frag(USUARIO, 1, "a", 2, 1, 0.2f, 0)));

        assertThat(almacen.buscar(USUARIO, null, new float[]{1, 0, 0}, MODELO, 2, 0.3)).hasSize(2);
    }

    @Test
    void nuncaMezclaUsuarios() {
        almacen.guardar(List.of(frag(USUARIO, 1, "mio", 0, 1, 0, 0), frag(OTRO, 1, "ajeno", 0, 1, 0, 0)));

        assertThat(almacen.buscar(USUARIO, null, new float[]{1, 0, 0}, MODELO, 5, 0.3))
            .extracting(FragmentoEncontrado::materialId).containsExactly("mio");
        assertThat(almacen.contarDeUsuario(USUARIO)).isEqualTo(1);
        assertThat(almacen.contarDeUsuario(OTRO)).isEqualTo(1);
    }

    @Test
    void filtraPorMateriaCuandoSeIndica() {
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 1, 0, 0), frag(USUARIO, 2, "b", 0, 1, 0, 0)));

        assertThat(almacen.buscar(USUARIO, 2, new float[]{1, 0, 0}, MODELO, 5, 0.3))
            .extracting(FragmentoEncontrado::materialId).containsExactly("b");
    }

    @Test
    void ignoraOtroModeloYOtroLargoDeVector() {
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 1, 0, 0)));

        assertThat(almacen.buscar(USUARIO, null, new float[]{1, 0, 0}, "otro-modelo", 5, 0.3)).isEmpty();
        assertThat(almacen.buscar(USUARIO, null, new float[]{1, 0}, MODELO, 5, 0.3)).isEmpty();
    }

    @Test
    void guardarElMismoFragmentoLoReemplazaYNoLoDuplica() {
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 1, 0, 0)));
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 0, 1, 0)));

        assertThat(almacen.contarDeMaterial(USUARIO, "a")).isEqualTo(1);
        assertThat(almacen.buscar(USUARIO, null, new float[]{0, 1, 0}, MODELO, 5, 0.3)).hasSize(1);
    }

    @Test
    void borrarDeMaterialSoloBorraEseMaterialDeEseUsuario() {
        almacen.guardar(List.of(frag(USUARIO, 1, "a", 0, 1, 0, 0), frag(USUARIO, 1, "b", 0, 1, 0, 0), frag(OTRO, 1, "a", 0, 1, 0, 0)));

        almacen.borrarDeMaterial(USUARIO, "a");

        assertThat(almacen.contarDeMaterial(USUARIO, "a")).isZero();
        assertThat(almacen.contarDeMaterial(USUARIO, "b")).isEqualTo(1);
        assertThat(almacen.contarDeMaterial(OTRO, "a")).isEqualTo(1);
    }

    @Test
    void siempreEstaDisponible() {
        assertThat(almacen.disponible()).isTrue();
    }
}
