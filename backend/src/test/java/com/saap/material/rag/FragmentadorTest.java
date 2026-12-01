package com.saap.material.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

// El fragmentador es logica pura: se prueba sin Spring ni bases de datos.
class FragmentadorTest {

    private static String repetir(String palabra, int veces) {
        return String.join(" ", Collections.nCopies(veces, palabra));
    }

    @Test
    void unTextoVacioONuloNoDaFragmentos() {
        assertThat(Fragmentador.fragmentar(null)).isEmpty();
        assertThat(Fragmentador.fragmentar("")).isEmpty();
        assertThat(Fragmentador.fragmentar("  \n \n\n  ")).isEmpty();
    }

    @Test
    void unTextoCortoEsUnSoloFragmento() {
        List<String> fragmentos = Fragmentador.fragmentar("La derivada mide la tasa de cambio.");

        assertThat(fragmentos).containsExactly("La derivada mide la tasa de cambio.");
    }

    @Test
    void seNormalizanLosEspaciosYLosSaltosDeLineaSimples() {
        // un salto de linea simple (tipico de un PDF) es parte del mismo parrafo
        List<String> fragmentos = Fragmentador.fragmentar("Una   linea\ncortada   en dos.\r\n");

        assertThat(fragmentos).containsExactly("Una linea cortada en dos.");
    }

    @Test
    void dosParrafosQueNoEntranJuntosSeSeparanEnElCorteDeParrafo() {
        String parrafo1 = repetir("alfa", 100); // 499 caracteres
        String parrafo2 = repetir("beta", 100);

        List<String> fragmentos = Fragmentador.fragmentar(parrafo1 + "\n\n" + parrafo2);

        assertThat(fragmentos).hasSize(2);
        assertThat(fragmentos.get(0)).isEqualTo(parrafo1);
        assertThat(fragmentos.get(1)).endsWith(parrafo2);
    }

    @Test
    void dosParrafosCortosEntranEnUnMismoFragmento() {
        List<String> fragmentos = Fragmentador.fragmentar("Primer parrafo.\n\nSegundo parrafo.");

        assertThat(fragmentos).containsExactly("Primer parrafo.\n\nSegundo parrafo.");
    }

    @Test
    void elFragmentoSiguienteArrancaConLaColaDelAnterior() {
        String parrafo1 = repetir("alfa", 100);
        String parrafo2 = repetir("beta", 100);

        List<String> fragmentos = Fragmentador.fragmentar(parrafo1 + "\n\n" + parrafo2);

        // la superposicion evita perder una idea que quedo cortada entre dos fragmentos
        assertThat(fragmentos.get(1)).startsWith("alfa");
        assertThat(fragmentos.get(1).length()).isGreaterThan(parrafo2.length());
    }

    @Test
    void unParrafoMuyLargoSeCortaEnPalabrasYNingunFragmentoSePasaDelMaximo() {
        String largo = repetir("palabra", 1000); // ~8000 caracteres sin saltos de parrafo

        List<String> fragmentos = Fragmentador.fragmentar(largo);

        assertThat(fragmentos.size()).isGreaterThan(5);
        int maximo = Fragmentador.TAMANIO_MAXIMO + Fragmentador.SUPERPOSICION + 1;
        assertThat(fragmentos).allSatisfy(f -> {
            assertThat(f.length()).isLessThanOrEqualTo(maximo);
            assertThat(f).doesNotStartWith(" ").doesNotEndWith(" ");
            // se corta en palabras enteras: nunca queda "palabr" ni "abra"
            assertThat(f.split(" ")).allMatch(p -> p.equals("palabra"));
        });
    }

    @Test
    void unaPalabraGiganteSinEspaciosSeCortaDeTodosModos() {
        String sinEspacios = "x".repeat(2000);

        List<String> fragmentos = Fragmentador.fragmentar(sinEspacios);

        assertThat(fragmentos.size()).isGreaterThanOrEqualTo(3);
        assertThat(fragmentos).allMatch(f -> f.length() <= Fragmentador.TAMANIO_MAXIMO + Fragmentador.SUPERPOSICION + 1);
    }

    @Test
    void unBloqueLargoSinParrafosSeCortaAlFinalDeUnaOracion() {
        // 60 oraciones de ~50 caracteres, todas seguidas (sin lineas en blanco): un unico bloque de ~3000 caracteres
        StringBuilder texto = new StringBuilder();
        for (int i = 1; i <= 60; i++) {
            texto.append("La oracion numero ").append(i).append(" explica un concepto de la materia. ");
        }

        List<String> fragmentos = Fragmentador.fragmentar(texto.toString().trim());

        assertThat(fragmentos.size()).isGreaterThan(3);
        // ningun fragmento termina a mitad de una oracion
        assertThat(fragmentos).allSatisfy(f -> assertThat(f).endsWith("materia."));
    }

    @Test
    void siLaUnicaOracionCortaEstaAntesDeLaMitadSeCortaEnUnEspacio() {
        // un punto a los 50 caracteres y despues 1500 caracteres sin ninguno: no se hace un fragmento diminuto
        String texto = "Una frase inicial corta que termina aca mismo. " + repetir("palabra", 200);

        List<String> fragmentos = Fragmentador.fragmentar(texto);

        assertThat(fragmentos.get(0).length()).isGreaterThan(Fragmentador.TAMANIO_MAXIMO / 2);
        assertThat(fragmentos.get(0)).doesNotEndWith(".");
    }

    @Test
    void lasLineasEnBlancoSiguenSiendoLosCortesPreferidos() {
        // tres parrafos: los dos primeros (395 caracteres cada uno) entran juntos en el primer fragmento y el tercero abre el segundo
        String a = repetir("alfa", 79) + "."; // 395 caracteres
        String b = repetir("beta", 79) + "."; // 395: juntos, con el corte de parrafo, suman 792 (entran en 800)
        String c = repetir("gamma", 70) + ".";

        List<String> fragmentos = Fragmentador.fragmentar(a + "\n\n" + b + "\n\n" + c);

        assertThat(fragmentos).hasSize(2);
        assertThat(fragmentos.get(0)).isEqualTo(a + "\n\n" + b);
        assertThat(fragmentos.get(1)).endsWith(c);
    }

    @Test
    void noSePierdeNingunaPalabraAlFragmentar() {
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            texto.append("termino").append(i).append(i % 20 == 19 ? "\n\n" : " ");
        }

        String todo = String.join(" ", Fragmentador.fragmentar(texto.toString())) + " ";

        for (int i = 0; i < 400; i++) {
            assertThat(todo).as("termino" + i).containsPattern("termino" + i + "[ \\n]");
        }
    }
}
