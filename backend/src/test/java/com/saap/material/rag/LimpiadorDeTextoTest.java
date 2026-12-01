package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// La limpieza es logica pura: se prueba sin Spring. Los ejemplos de diagramas salen de los apuntes reales.
class LimpiadorDeTextoTest {

    @Test
    void unTextoNuloOVacioDaVacio() {
        assertThat(LimpiadorDeTexto.limpiar(null)).isEmpty();
        assertThat(LimpiadorDeTexto.limpiar("")).isEmpty();
    }

    @Test
    void unTextoSinDiagramasQuedaIgual() {
        String texto = "La derivada mide el cambio.\nSe calcula con el limite.\n\nOtro parrafo, con 3 ideas: a, b y c.";

        assertThat(LimpiadorDeTexto.limpiar(texto)).isEqualTo(texto);
    }

    @Test
    void lasLineasDePuraDecoracionSeDescartan() {
        String diagrama = "Antes\n+---------------------------------------+\n|\n+-------------------+-------------------+\n"
            + "v                   v                   v\n├────────────────────────┼─────────────────┤\nDespues";

        assertThat(LimpiadorDeTexto.limpiar(diagrama)).isEqualTo("Antes\nDespues");
    }

    @Test
    void unaCajaConTextoPierdeSoloLosBordes() {
        assertThat(LimpiadorDeTexto.limpiar("|              TECNOLOGÍA RAID            |")).isEqualTo("TECNOLOGÍA RAID");
        assertThat(LimpiadorDeTexto.limpiar("│  ESTADO DEL HOST         │")).isEqualTo("ESTADO DEL HOST");
    }

    @Test
    void unaCajaConVariasColumnasMantieneLosTextosSeparados() {
        String resultado = LimpiadorDeTexto.limpiar("│    HOST APAGADO     │                         │   HOST ENCENDIDO    │");

        assertThat(resultado).isEqualTo("HOST APAGADO | HOST ENCENDIDO");
    }

    @Test
    void lasFlechasDibujadasPasanASimbolosYSeConservaElOrden() {
        String resultado = LimpiadorDeTexto.limpiar("[1. Asegurar la escena] ──> [2. Identificar y recolectar] ──> [3. Preservar evidencias]");

        assertThat(resultado).isEqualTo("[1. Asegurar la escena] → [2. Identificar y recolectar] → [3. Preservar evidencias]");
        assertThat(LimpiadorDeTexto.limpiar("paso uno --> paso dos")).isEqualTo("paso uno → paso dos");
    }

    @Test
    void unaFlechaDeRetornoConSuConectorSeSimplifica() {
        String resultado = LimpiadorDeTexto.limpiar("[5. Finalización] <── [4. Evaluar resultado] <──────────┘");

        assertThat(resultado).doesNotContain("─").doesNotContain("┘");
        assertThat(resultado).contains("[5. Finalización]").contains("[4. Evaluar resultado]").contains("←");
    }

    @Test
    void unaFilaDeTablaDelExtractorNoSeToca() {
        // ASI arma ExtractorTextoDocumentos las tablas: "celda | celda"
        assertThat(LimpiadorDeTexto.limpiar("Evento | Probabilidad\nLluvia | 0,3")).isEqualTo("Evento | Probabilidad\nLluvia | 0,3");
    }

    @Test
    void unBordeDeUnSoloLadoNoSeToca() {
        // podria ser una fila de tabla con la primera celda vacia
        assertThat(LimpiadorDeTexto.limpiar("| 0,3 y mas")).isEqualTo("| 0,3 y mas");
    }

    @Test
    void laTipografiaNormalNoSeConfundeConDecoracion() {
        String texto = "- un item de lista\n* otro item\n1. Primero\nV. Cinco en numeros romanos\nrango 10-20 y a-b\nExplicacion: ver nota.";

        assertThat(LimpiadorDeTexto.limpiar(texto)).isEqualTo(texto);
    }

    @Test
    void unaVSolaEnMayusculaNoEsPuntaDeFlecha() {
        assertThat(LimpiadorDeTexto.limpiar("V")).isEqualTo("V");
    }

    @Test
    void lasLineasEnBlancoSeConservanPeroNoQuedanTresSeguidas() {
        String texto = "Parrafo uno\n\n+------+\n\n+------+\n\nParrafo dos";

        // las dos lineas de decoracion desaparecen y quedan solo los limites de parrafo
        assertThat(LimpiadorDeTexto.limpiar(texto)).isEqualTo("Parrafo uno\n\nParrafo dos");
    }

    @Test
    void unDiagramaCompletoQuedaComoTextoLegible() {
        String diagrama = String.join("\n",
            "+-------------------------------------------------------+",
            "|              ORIGEN DE LOS ERRORES EN SI              |",
            "+-------------------------------------------------------+",
            "|",
            "+-------------------+-------------------+-------------------+",
            "|                   |                   |                   |",
            "v                   v                   v                   v",
            "[  FÍSICOS  ]       [ DE DISEÑO ]    [ FUNCIONAMIENTO ]     [ DEL ENTORNO ]");

        assertThat(LimpiadorDeTexto.limpiar(diagrama))
            .isEqualTo("ORIGEN DE LOS ERRORES EN SI\n[ FÍSICOS ] [ DE DISEÑO ] [ FUNCIONAMIENTO ] [ DEL ENTORNO ]");
    }
}
