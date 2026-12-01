package com.saap.material.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

// Parametros de la busqueda del RAG (application.yml, saap.rag.*).
//   embeddings: openai (el real) o simulado (sin red ni API key).
//   fragmentosPorConsulta: cuantos fragmentos se le dan a la IA como maximo. Pocos = respuesta
//     enfocada y barata; muchos = mas contexto pero mas costo y mas ruido.
//   umbralSimilitud: similitud coseno minima para considerar que un fragmento "contesta" la
//     pregunta. Si ninguno lo supera, el agente dice que no lo encuentra en el material en vez de
//     inventar. Con text-embedding-3-small lo relacionado suele dar 0,40 o mas y lo no relacionado
//     menos de 0,20: el valor inicial es una estimacion que se ajusta en la etapa T6 con la API real.
@Component
@ConfigurationProperties(prefix = "saap.rag")
public class ConfiguracionRag {

    private String embeddings = "openai";
    private int fragmentosPorConsulta = 5;
    private double umbralSimilitud = 0.30;

    public String getEmbeddings() {
        return embeddings;
    }

    public void setEmbeddings(String embeddings) {
        this.embeddings = embeddings;
    }

    public int getFragmentosPorConsulta() {
        return fragmentosPorConsulta;
    }

    public void setFragmentosPorConsulta(int fragmentosPorConsulta) {
        this.fragmentosPorConsulta = fragmentosPorConsulta;
    }

    public double getUmbralSimilitud() {
        return umbralSimilitud;
    }

    public void setUmbralSimilitud(double umbralSimilitud) {
        this.umbralSimilitud = umbralSimilitud;
    }
}
