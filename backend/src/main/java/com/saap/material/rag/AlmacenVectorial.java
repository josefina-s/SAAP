package com.saap.material.rag;

import java.util.List;

// El "corpus de conocimiento" del RAG: donde viven los fragmentos de los materiales que el
// estudiante decidio agregar, cada uno con su vector (embedding). Es una interfaz para poder
// usar Qdrant (la base vectorial real) o una version en memoria para los tests y el modo simulado,
// igual que AgenteIA y ProveedorEmbeddings.
//
// Regla de seguridad: toda busqueda, conteo y borrado se hace SIEMPRE filtrando por usuario_id.
// No existe ningun metodo que devuelva fragmentos sin indicar de que estudiante son.
//
// Si la base vectorial no responde, los metodos lanzan CorpusNoDisponibleException.
public interface AlmacenVectorial {

    // Guarda los fragmentos de un material (con su vector). Si ya existia un fragmento con el mismo
    // material y el mismo orden, se reemplaza.
    void guardar(List<Fragmento> fragmentos);

    // Los fragmentos mas parecidos al vector de la pregunta, de mayor a menor similitud (coseno).
    //   - materiaId puede ser null para buscar en todo el corpus del estudiante.
    //   - modelo: solo se comparan vectores calculados con el mismo modelo de embeddings.
    //   - umbral: similitud minima; los fragmentos por debajo no se devuelven.
    List<FragmentoEncontrado> buscar(Integer usuarioId, Integer materiaId, float[] vectorPregunta, String modelo,
                                     int limite, double umbral);

    // Borra todos los fragmentos de un material del estudiante.
    void borrarDeMaterial(Integer usuarioId, String materialId);

    long contarDeMaterial(Integer usuarioId, String materialId);

    long contarDeUsuario(Integer usuarioId);

    // Si la base vectorial responde (lo usa GET /api/health). No lanza excepciones.
    boolean disponible();
}
