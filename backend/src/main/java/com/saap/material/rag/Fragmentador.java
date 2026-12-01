package com.saap.material.rag;

import java.util.ArrayList;
import java.util.List;

// RAG, paso 1 de la indexacion: partir el texto de un material en fragmentos chicos.
//
// Por que se fragmenta: un embedding resume UN texto en un vector. Si se calculara uno solo para
// un apunte de 50 paginas, el vector seria un promedio de todo y no se parecería a ninguna
// pregunta concreta. Con fragmentos de unos 800 caracteres (un par de parrafos), cada vector
// representa una idea y se puede buscar la que responde la pregunta. Ademas, a la IA solo se le
// envian los 3 a 5 fragmentos mas parecidos, no el apunte entero (menos costo y menos ruido).
//
// Como se corta:
//   1. Se separa el texto en parrafos (lineas en blanco). Un salto de linea simple no corta: los
//      PDF suelen cortar las lineas a mitad de oracion. Por eso los extractores (ExtractorTextoDocumentos)
//      entregan una linea en blanco entre parrafos; si un texto no las trae, todo es un unico bloque
//      (y se corta como en el paso 3).
//   2. Se van juntando parrafos mientras el fragmento no pase de TAMANIO_MAXIMO caracteres.
//   3. Un parrafo mas largo que el maximo se corta al final de la ultima oracion que entre (si esta en la
//      segunda mitad del maximo) o, si no, en el ultimo espacio que entre.
//   4. Cada fragmento arranca con la "cola" (SUPERPOSICION caracteres) del anterior, para que una
//      idea cortada justo en el limite aparezca completa en alguno de los dos.
// Es logica pura: no usa bases de datos ni la API, y por eso se prueba facil.
public final class Fragmentador {

    // Largo maximo del contenido propio de un fragmento, en caracteres.
    public static final int TAMANIO_MAXIMO = 800;
    // Cuantos caracteres del fragmento anterior se repiten al comienzo del siguiente.
    public static final int SUPERPOSICION = 100;

    private Fragmentador() {
        // clase de utilidades: no se instancia
    }

    public static List<String> fragmentar(String texto) {
        List<String> fragmentos = new ArrayList<>();
        if (texto == null || texto.isBlank()) {
            return fragmentos;
        }

        String cola = ""; // superposicion con el fragmento anterior
        StringBuilder propio = new StringBuilder();
        for (String pieza : piezas(texto)) {
            boolean noEntra = propio.length() > 0 && propio.length() + 2 + pieza.length() > TAMANIO_MAXIMO;
            if (noEntra) {
                String fragmento = conCola(cola, propio.toString());
                fragmentos.add(fragmento);
                cola = colaDe(fragmento);
                propio.setLength(0);
            }
            if (propio.length() > 0) {
                propio.append("\n\n");
            }
            propio.append(pieza);
        }
        if (propio.length() > 0) {
            fragmentos.add(conCola(cola, propio.toString()));
        }
        return fragmentos;
    }

    // Parrafos limpios (sin espacios repetidos ni saltos simples), ninguno mas largo que el maximo.
    private static List<String> piezas(String texto) {
        List<String> piezas = new ArrayList<>();
        for (String parrafo : texto.replace("\r\n", "\n").split("\\n\\s*\\n")) {
            String limpio = parrafo.replaceAll("\\s+", " ").trim();
            while (limpio.length() > TAMANIO_MAXIMO) {
                int corte = puntoDeCorte(limpio);
                piezas.add(limpio.substring(0, corte).trim());
                limpio = limpio.substring(corte).trim();
            }
            if (!limpio.isEmpty()) {
                piezas.add(limpio);
            }
        }
        return piezas;
    }

    // Donde cortar un parrafo que se pasa del maximo (el texto ya tiene los espacios normalizados).
    // Se prefiere el final de una oracion (".", "?" o "!" seguido de un espacio) para no partir una idea a la mitad;
    // pero solo si queda en la segunda mitad del maximo, para no hacer un fragmento diminuto. Si no hay, el ultimo espacio.
    private static int puntoDeCorte(String texto) {
        for (int i = TAMANIO_MAXIMO - 1; i >= TAMANIO_MAXIMO / 2; i--) {
            char c = texto.charAt(i);
            if ((c == '.' || c == '?' || c == '!') && texto.charAt(i + 1) == ' ') {
                return i + 1;
            }
        }
        int espacio = texto.lastIndexOf(' ', TAMANIO_MAXIMO);
        return espacio > 0 ? espacio : TAMANIO_MAXIMO; // una "palabra" gigante sin espacios: se corta igual
    }

    private static String conCola(String cola, String propio) {
        return cola.isEmpty() ? propio : cola + " " + propio;
    }

    // Los ultimos SUPERPOSICION caracteres, empezando en una palabra entera.
    private static String colaDe(String fragmento) {
        if (fragmento.length() <= SUPERPOSICION) {
            return fragmento;
        }
        int desde = fragmento.length() - SUPERPOSICION;
        int espacio = fragmento.indexOf(' ', desde);
        return espacio < 0 ? fragmento.substring(desde) : fragmento.substring(espacio + 1);
    }
}
