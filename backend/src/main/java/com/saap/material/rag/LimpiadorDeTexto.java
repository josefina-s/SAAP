package com.saap.material.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

// RAG, limpieza del texto extraido de un PDF, Word o PowerPoint antes de fragmentarlo.
//
// Muchos apuntes traen diagramas dibujados con caracteres:
//     +--------------------+            [1. Asegurar la escena] ──> [2. Identificar y recolectar]
//     |  TECNOLOGIA RAID   |
//     +----------+---------+
// Los bordes no dicen nada, pero ocupaban un 5% a un 22% de los fragmentos, diluian el vector de cada uno
// y le llegaban a la IA como ruido. Se limpian con tres reglas CONSERVADORAS (ante la duda, no se toca):
//   1. Una linea de PURA decoracion (sin una sola letra ni numero: "+-----+", "|", "v   v", "├──┼──┤") se descarta.
//   2. Una caja con texto ("|   TECNOLOGIA RAID   |") pierde solo los bordes de los extremos y queda el texto.
//      Si el borde esta de un solo lado no se toca (podria ser una fila de tabla con una celda vacia).
//   3. Las flechas dibujadas ("──>", "-->", "<──") pasan a "→" y "←": el ORDEN de los pasos es informacion.
// Nunca se toca una linea con texto que no tenga bordes, ni las tablas que arma el propio extractor
// ("celda | celda"). Tampoco se usa con los .txt y .md, donde un dibujo o una tabla puede ser intencional.
// Las lineas en blanco (limites de parrafo) se conservan; solo se evita que queden tres o mas seguidas.
public final class LimpiadorDeTexto {

    // Caracteres con los que se dibujan bordes y lineas (ASCII y de "dibujo de cajas" de Unicode).
    private static final String BORDES = "+-|_=<>^*~\\/.:'`"
        + "│┃─━┌┐└┘├┤┬┴┼┏┓┗┛┣┫┳┻╋╭╮╯╰═║╔╗╚╝╠╣╦╩╬▼▲►◄▶◀";
    // Bordes "fuertes": en una caja siempre son dibujo (el "." y ":" del conjunto de arriba pueden ser texto).
    private static final String BORDES_DE_CAJA = "|│┃║+┌┐└┘├┤┬┴┼╔╗╚╝╠╣╦╩╬";

    private static final Pattern FLECHA_DERECHA = Pattern.compile("[─━═\\-]{2,}[>▶►]|={2,}>");
    private static final Pattern FLECHA_IZQUIERDA = Pattern.compile("[<◀◄][─━═\\-]{2,}|<={2,}");
    private static final Pattern COLA_DE_CONECTOR = Pattern.compile("[─━═\\-]{2,}[┘┐┤]|[┘┐└┌]");
    private static final Pattern DIVISOR_VERTICAL = Pattern.compile("[│┃║]");
    // Reemplazo temporal de los bordes verticales de dibujo de cajas (un caracter del area de uso privado de Unicode,
    // que no aparece en ningun texto real).
    private static final String MARCA = "\uE000";
    private static final Pattern DIVISORES_SEGUIDOS = Pattern.compile(MARCA + "(\\s*" + MARCA + ")+");
    private static final Pattern LINEAS_EN_BLANCO = Pattern.compile("\\n{3,}");

    private LimpiadorDeTexto() {
        // clase de utilidades: no se instancia
    }

    public static String limpiar(String texto) {
        if (texto == null || texto.isEmpty()) {
            return texto == null ? "" : texto;
        }
        List<String> salida = new ArrayList<>();
        for (String linea : texto.replace("\r\n", "\n").split("\n", -1)) {
            if (esPuraDecoracion(linea)) {
                continue;
            }
            salida.add(limpiarLinea(linea));
        }
        return LINEAS_EN_BLANCO.matcher(String.join("\n", salida)).replaceAll("\n\n");
    }

    // Una linea sin letras ni numeros, hecha solo de bordes, y las "v" y "^" sueltas que son puntas de flecha
    // ("v        v        v"). Una linea en blanco NO es decoracion: es un limite de parrafo.
    static boolean esPuraDecoracion(String linea) {
        String sinEspacios = linea.strip();
        if (sinEspacios.isEmpty()) {
            return false;
        }
        for (String pieza : sinEspacios.split("\\s+")) {
            boolean puntaDeFlecha = pieza.equals("v"); // solo minuscula: una "V" sola puede ser un titulo en numeros romanos
            boolean soloBordes = pieza.chars().allMatch(c -> BORDES.indexOf(c) >= 0);
            if (!puntaDeFlecha && !soloBordes) {
                return false;
            }
        }
        return true;
    }

    private static boolean esBordeDeCaja(char c) {
        return BORDES_DE_CAJA.indexOf(c) >= 0 || c == MARCA.charAt(0);
    }

    private static String limpiarLinea(String linea) {
        String limpia = linea.strip();
        if (limpia.isEmpty()) {
            return "";
        }
        // Flechas: "──>" pasa a "→" y "<──" a "←"; las colas de conector ("────┘") se sacan.
        limpia = FLECHA_DERECHA.matcher(limpia).replaceAll(" → ");
        limpia = FLECHA_IZQUIERDA.matcher(limpia).replaceAll(" ← ");
        limpia = COLA_DE_CONECTOR.matcher(limpia).replaceAll(" ");
        limpia = limpia.strip();
        // Los bordes verticales de "dibujo de cajas" se marcan con un caracter especial, para juntar los que quedan
        // pegados (dos cajas lado a lado) en un solo divisor y no tocar los "|" comunes (las tablas del extractor).
        limpia = DIVISOR_VERTICAL.matcher(limpia).replaceAll(MARCA);
        limpia = DIVISORES_SEGUIDOS.matcher(limpia).replaceAll(MARCA);
        // Caja con texto: borde en AMBOS extremos. Se sacan los bordes de los extremos y quedan los de adentro.
        if (!limpia.isEmpty() && esBordeDeCaja(limpia.charAt(0)) && esBordeDeCaja(limpia.charAt(limpia.length() - 1))) {
            limpia = limpia.replaceAll("^[|+\\s" + MARCA + "]+|[|+\\s" + MARCA + "]+$", "");
        }
        limpia = limpia.replace(MARCA, " | ");
        return limpia.replaceAll("\\s+", " ").strip();
    }
}
