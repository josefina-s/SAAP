package com.saap.material.rag;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// Embeddings "de juguete" que no usan red ni API key (saap.rag.embeddings=simulado). Sirven para
// los tests y para ensayar el flujo completo sin gastar. NO entienden significado como un modelo
// real: solo cuentan palabras. Cada palabra (sin acentos, en minuscula, de 3 letras o mas) se
// asigna a una de las 512 posiciones del vector segun su hash, y al final se normaliza el vector.
// Dos textos con palabras en comun dan vectores parecidos; sin palabras en comun, casi ortogonales.
// Es determinístico: el mismo texto siempre da el mismo vector.
@Component
@ConditionalOnProperty(name = "saap.rag.embeddings", havingValue = "simulado")
public class EmbeddingsSimulado implements ProveedorEmbeddings {

    public static final int DIMENSIONES = 512;

    private static final Pattern PALABRA = Pattern.compile("[a-z0-9]{3,}");

    @Override
    public List<float[]> generar(List<String> textos) {
        List<float[]> vectores = new ArrayList<>();
        for (String texto : textos) {
            vectores.add(vectorDe(texto));
        }
        return vectores;
    }

    @Override
    public String modelo() {
        return "simulado-" + DIMENSIONES;
    }

    private float[] vectorDe(String texto) {
        float[] vector = new float[DIMENSIONES];
        Matcher palabras = PALABRA.matcher(sinAcentos(texto).toLowerCase(Locale.ROOT));
        while (palabras.find()) {
            vector[Math.floorMod(palabras.group().hashCode(), DIMENSIONES)] += 1;
        }
        double norma = 0;
        for (float x : vector) {
            norma += x * x;
        }
        if (norma > 0) {
            float largo = (float) Math.sqrt(norma);
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= largo;
            }
        }
        return vector;
    }

    private static String sinAcentos(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}
