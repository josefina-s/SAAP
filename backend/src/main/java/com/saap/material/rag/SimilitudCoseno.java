package com.saap.material.rag;

// RAG, paso 3 de la busqueda: medir cuanto se parecen dos vectores (embeddings).
//
// Un embedding es una lista de numeros (512 en SAAP) que representa el significado de un texto:
// dos textos que hablan de lo mismo dan vectores que "apuntan hacia el mismo lado". La similitud
// coseno mide justamente el angulo entre dos vectores:
//
//                       a . b            (producto escalar)
//     coseno(a, b) = -------------
//                     |a| * |b|          (largo de cada vector)
//
//   1  = misma direccion (mismo significado)   0 = nada en comun   -1 = opuestos
// No importa el largo de los vectores, solo la direccion. Es la medida estandar en busqueda
// semantica y no requiere ninguna libreria: son tres sumas.
public final class SimilitudCoseno {

    private SimilitudCoseno() {
        // clase de utilidades: no se instancia
    }

    public static double calcular(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("Los vectores tienen distinta longitud: " + a.length + " y " + b.length);
        }
        double producto = 0;
        double normaA = 0;
        double normaB = 0;
        for (int i = 0; i < a.length; i++) {
            producto += (double) a[i] * b[i];
            normaA += (double) a[i] * a[i];
            normaB += (double) b[i] * b[i];
        }
        if (normaA == 0 || normaB == 0) {
            return 0; // un vector nulo no se parece a nada (y evita dividir por cero)
        }
        return producto / (Math.sqrt(normaA) * Math.sqrt(normaB));
    }
}
