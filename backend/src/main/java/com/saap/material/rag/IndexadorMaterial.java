package com.saap.material.rag;

import com.saap.material.dto.MaterialResponse;
import com.saap.material.excepcion.IndexadoEnCursoException;
import com.saap.material.excepcion.MaterialNoEncontradoException;
import com.saap.material.excepcion.MaterialNoIndexableException;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.ExtensionesPermitidas;
import com.saap.material.model.Material;
import com.saap.material.model.TipoMaterial;
import com.saap.material.repository.MaterialRepository;
import com.saap.material.service.AlmacenArchivos;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Corpus de conocimiento: agregar un material al corpus (indexarlo) o quitarlo. Solo ocurre cuando
// el estudiante lo pide; subir un archivo NUNCA lo indexa solo.
//
// Agregar al corpus (RAG, fase 1):
//   archivo --(ExtractorTexto)--> texto --(Fragmentador)--> fragmentos --(ProveedorEmbeddings)--> vectores
//        --> corpus (AlmacenVectorial = Qdrant), y el material pasa a estado EN_CORPUS
//
// Reglas importantes:
//   - Es idempotente: si el material ya estaba en el corpus, se reemplazan sus fragmentos (no se duplican).
//   - Un fallo de la extraccion o de los embeddings NUNCA pierde el archivo: el material queda en
//     estado ERROR con el motivo, FUERA del corpus (sus fragmentos viejos se borran para que el estado
//     diga la verdad), y se puede reintentar.
//   - Si la base vectorial no responde, se avisa con CorpusNoDisponibleException y el material
//     queda como estaba.
//   - Solo se pueden agregar archivos con texto extraible (PDF, Word, PowerPoint, txt, md).
//   - El mismo material no se puede agregar dos veces a la vez.
//   - Todo se filtra por el usuario autenticado: el material de otro usuario da 404.
// No es @Transactional a proposito: llama a APIs externas que pueden tardar y no usa Postgres.
@Service
public class IndexadorMaterial {

    private static final Logger log = LoggerFactory.getLogger(IndexadorMaterial.class);

    // Lo que ve el estudiante cuando falla la extraccion del texto o el calculo de los embeddings (Kimi, OpenAI,
    // sin API key, sin conexion...). El detalle tecnico (por ejemplo un 400 de Kimi en chino) no se le muestra:
    // queda solo en el log del backend.
    static final String MOTIVO_ERROR_AL_CARGAR = "Ocurrió un error al intentar cargar tu material, intenta más tarde";

    private final MaterialRepository materialRepository;
    private final AlmacenVectorial almacenVectorial;
    private final AlmacenArchivos almacen;
    private final List<ExtractorTexto> extractores;
    private final ProveedorEmbeddings embeddings;
    // Ids de los materiales que se estan agregando ahora mismo en este backend (evita el doble disparo).
    private final Set<String> enProceso = ConcurrentHashMap.newKeySet();

    public IndexadorMaterial(MaterialRepository materialRepository, AlmacenVectorial almacenVectorial,
                             AlmacenArchivos almacen, List<ExtractorTexto> extractores, ProveedorEmbeddings embeddings) {
        this.materialRepository = materialRepository;
        this.almacenVectorial = almacenVectorial;
        this.almacen = almacen;
        this.extractores = extractores;
        this.embeddings = embeddings;
    }

    // ---- Agregar al corpus -------------------------------------------------------------------------

    // Agrega (o vuelve a agregar) un material del usuario al corpus. El resultado de un fallo de la IA
    // no es una excepcion: el material queda en estado ERROR y la respuesta lo informa.
    public MaterialResponse agregarAlCorpus(Integer usuarioId, String materialId) {
        Material material = materialRepository.findByIdAndUsuarioId(materialId, usuarioId)
            .orElseThrow(() -> new MaterialNoEncontradoException(materialId));
        ArchivoMaterial archivo = material.getArchivo();
        if (material.getTipo() != TipoMaterial.ARCHIVO || archivo == null) {
            throw new MaterialNoIndexableException("Los videos y enlaces no tienen texto: no se pueden agregar a la biblioteca");
        }
        ExtractorTexto extractor = extractores.stream().filter(e -> e.soporta(archivo.getExtension())).findFirst().orElse(null);
        if (extractor == null || !ExtensionesPermitidas.esIndexable(archivo.getExtension())) {
            throw new MaterialNoIndexableException("No se puede agregar a la biblioteca un archivo ." + archivo.getExtension()
                + ": solo " + ExtensionesPermitidas.indexablesLegible());
        }
        if (!enProceso.add(materialId)) {
            throw new IndexadoEnCursoException();
        }
        try {
            return MaterialResponse.de(procesar(material, archivo, extractor));
        } finally {
            enProceso.remove(materialId);
        }
    }

    private Material procesar(Material material, ArchivoMaterial archivo, ExtractorTexto extractor) {
        // Si la base vectorial no esta, se avisa ya (antes de gastar la extraccion y los embeddings).
        if (!almacenVectorial.disponible()) {
            throw new CorpusNoDisponibleException("Qdrant no responde");
        }
        EstadoIndexado anterior = material.getIndexado();
        String motivoAnterior = material.getMotivoIndexado();
        Integer fragmentosAnteriores = material.getCantidadFragmentos();
        guardarEstado(material, EstadoIndexado.INDEXANDO, null, null);

        try {
            Path ruta = almacen.ubicar(archivo.getRuta());
            if (ruta == null) {
                return fallar(material, "El archivo ya no esta en el disco");
            }

            // 1. texto del archivo   2. fragmentos   3. un vector por fragmento
            TextoExtraido extraido = extractor.extraerConAviso(ruta, archivo.getNombreOriginal());
            String texto = extraido.texto();
            List<String> trozos = Fragmentador.fragmentar(texto);
            if (trozos.isEmpty()) {
                return fallar(material, "No se encontro texto en el archivo (si es un PDF escaneado, es una imagen y no se puede leer)");
            }
            List<float[]> vectores = embeddings.generar(trozos);

            // 4. recien con todo calculado se reemplaza lo que hubiera en el corpus
            List<Fragmento> fragmentos = new ArrayList<>();
            for (int i = 0; i < trozos.size(); i++) {
                fragmentos.add(new Fragmento(material.getUsuarioId(), material.getMateriaId(), material.getUnidadId(),
                    material.getId(), material.getTitulo(), i, trozos.get(i), vectores.get(i), embeddings.modelo()));
            }
            almacenVectorial.borrarDeMaterial(material.getUsuarioId(), material.getId());
            almacenVectorial.guardar(fragmentos);
            // Si buena parte del archivo eran imagenes, el material queda en la biblioteca pero con un aviso para la estudiante
            return guardarEstado(material, EstadoIndexado.EN_CORPUS, extraido.aviso(), fragmentos.size());
        } catch (CorpusNoDisponibleException ex) {
            // El corpus no responde: no es un problema del material. Queda como estaba y se avisa.
            guardarEstado(material, anterior == null ? EstadoIndexado.SIN_INDEXAR : anterior, motivoAnterior, fragmentosAnteriores);
            throw ex;
        } catch (ArchivoNoProcesableException ex) {
            // Un problema del archivo que la estudiante puede resolver (muy largo, con contrasena): se le dice tal cual.
            return fallar(material, ex.getMessage());
        } catch (ExtraccionTextoException | EmbeddingsNoDisponibleException ex) {
            log.warn("No se pudo agregar el material {} al corpus: {}", material.getId(), ex.getMessage());
            return fallar(material, MOTIVO_ERROR_AL_CARGAR);
        } catch (RuntimeException ex) {
            log.error("Error inesperado al agregar el material {} al corpus", material.getId(), ex);
            return fallar(material, MOTIVO_ERROR_AL_CARGAR);
        }
    }

    // El material queda en ERROR y fuera del corpus: si estaba de antes, sus fragmentos viejos se borran
    // para que el estado diga la verdad (el archivo no se toca; "Reintentar" lo vuelve a intentar).
    private Material fallar(Material material, String motivo) {
        try {
            almacenVectorial.borrarDeMaterial(material.getUsuarioId(), material.getId());
        } catch (CorpusNoDisponibleException ignorada) {
            log.warn("No se pudieron borrar los fragmentos viejos del material {}: el corpus no responde", material.getId());
        }
        return guardarEstado(material, EstadoIndexado.ERROR, motivo, null);
    }

    // ---- Quitar del corpus ------------------------------------------------------------------------------

    // Borra los fragmentos del material del corpus. El archivo y el material se conservan, y queda SIN_INDEXAR.
    public MaterialResponse quitarDelCorpus(Integer usuarioId, String materialId) {
        Material material = materialRepository.findByIdAndUsuarioId(materialId, usuarioId)
            .orElseThrow(() -> new MaterialNoEncontradoException(materialId));
        if (material.getTipo() != TipoMaterial.ARCHIVO) {
            throw new MaterialNoIndexableException("Los videos y enlaces no estan en la biblioteca");
        }
        if (enProceso.contains(materialId)) {
            throw new IndexadoEnCursoException();
        }
        almacenVectorial.borrarDeMaterial(usuarioId, materialId); // si Qdrant no responde, el estado no cambia
        return MaterialResponse.de(guardarEstado(material, EstadoIndexado.SIN_INDEXAR, null, null));
    }

    private Material guardarEstado(Material material, EstadoIndexado estado, String motivo, Integer cantidadFragmentos) {
        material.marcarIndexado(estado, motivo, cantidadFragmentos);
        return materialRepository.save(material);
    }
}
