package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class SimilitudCosenoTest {

    @Test
    void dosVectoresIgualesTienenSimilitudUno() {
        assertThat(SimilitudCoseno.calcular(new float[] {1, 2, 3}, new float[] {1, 2, 3})).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void laEscalaDelVectorNoCambiaLaSimilitud() {
        // el coseno compara la direccion, no el largo
        assertThat(SimilitudCoseno.calcular(new float[] {1, 2, 3}, new float[] {10, 20, 30})).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void dosVectoresPerpendicularesTienenSimilitudCero() {
        assertThat(SimilitudCoseno.calcular(new float[] {1, 0}, new float[] {0, 1})).isZero();
    }

    @Test
    void dosVectoresOpuestosTienenSimilitudMenosUno() {
        assertThat(SimilitudCoseno.calcular(new float[] {1, 1}, new float[] {-1, -1})).isCloseTo(-1.0, within(1e-6));
    }

    @Test
    void unVectorNuloNoSeParecePorNadaYNoDivideEnCero() {
        assertThat(SimilitudCoseno.calcular(new float[] {0, 0}, new float[] {1, 1})).isZero();
    }

    @Test
    void vectoresDeDistintaLongitudSeRechazan() {
        assertThatThrownBy(() -> SimilitudCoseno.calcular(new float[] {1, 2}, new float[] {1, 2, 3}))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
