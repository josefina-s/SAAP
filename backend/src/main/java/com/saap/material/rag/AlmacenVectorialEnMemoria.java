package com.saap.material.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

// Corpus en memoria, sin red (saap.vectores=memoria). Sirve para los tests y para ensayar el
// flujo completo sin Qdrant. Arranca vacio y se pierde al reiniciar el backend: el corpus se
// llena agregando materiales por la API.
// Hace lo mismo que Qdrant: filtra por usuario (y materia) y modelo, calcula el coseno, aplica el
// umbral y devuelve los mas parecidos. Con miles de fragmentos tarda milisegundos.
@Component
@ConditionalOnProperty(name = "saap.vectores", havingValue = "memoria")
public class AlmacenVectorialEnMemoria implements AlmacenVectorial {

    private final List<Fragmento> fragmentos = new ArrayList<>();

    @Override
    public synchronized void guardar(List<Fragmento> nuevos) {
        for (Fragmento nuevo : nuevos) {
            // Mismo material y mismo orden = el mismo punto: se reemplaza (igual que en Qdrant).
            fragmentos.removeIf(f -> f.getMaterialId().equals(nuevo.getMaterialId()) && f.getOrden() == nuevo.getOrden());
            fragmentos.add(nuevo);
        }
    }

    @Override
    public synchronized List<FragmentoEncontrado> buscar(Integer usuarioId, Integer materiaId, float[] vectorPregunta,
                                                         String modelo, int limite, double umbral) {
        List<FragmentoEncontrado> encontrados = new ArrayList<>();
        for (Fragmento f : fragmentos) {
            boolean elegible = f.getUsuarioId().equals(usuarioId)
                && (materiaId == null || materiaId.equals(f.getMateriaId()))
                && modelo.equals(f.getModelo())
                && f.getVector() != null && f.getVector().length == vectorPregunta.length;
            if (!elegible) {
                continue;
            }
            double similitud = SimilitudCoseno.calcular(vectorPregunta, f.getVector());
            if (similitud >= umbral) {
                encontrados.add(new FragmentoEncontrado(f.getMaterialId(), f.getTitulo(), f.getMateriaId(),
                    f.getUnidadId(), f.getOrden(), f.getTexto(), similitud));
            }
        }
        encontrados.sort(Comparator.comparingDouble(FragmentoEncontrado::similitud).reversed());
        return encontrados.size() > limite ? new ArrayList<>(encontrados.subList(0, limite)) : encontrados;
    }

    @Override
    public synchronized void borrarDeMaterial(Integer usuarioId, String materialId) {
        fragmentos.removeIf(f -> f.getUsuarioId().equals(usuarioId) && f.getMaterialId().equals(materialId));
    }

    @Override
    public synchronized long contarDeMaterial(Integer usuarioId, String materialId) {
        return fragmentos.stream().filter(f -> f.getUsuarioId().equals(usuarioId) && f.getMaterialId().equals(materialId)).count();
    }

    @Override
    public synchronized long contarDeUsuario(Integer usuarioId) {
        return fragmentos.stream().filter(f -> f.getUsuarioId().equals(usuarioId)).count();
    }

    @Override
    public boolean disponible() {
        return true;
    }
}
