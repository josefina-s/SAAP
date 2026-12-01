package com.saap.material.dto;

import com.saap.common.util.ZonaHoraria;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EnlaceMaterial;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.ExtensionesPermitidas;
import com.saap.material.model.Material;

import java.time.LocalDateTime;
import java.util.List;

// Un material de estudio tal como lo ve el frontend (fecha en hora de Buenos Aires).
// archivo se completa si tipo = ARCHIVO; enlace si tipo = VIDEO o ENLACE.
public record MaterialResponse(
    String id,
    Integer materiaId,
    Integer unidadId,
    String tipo,
    String titulo,
    LocalDateTime fechaCarga,
    List<String> tags,
    ArchivoResponse archivo,
    EnlaceResponse enlace,
    String indexado,
    String indexadoMotivo,
    Integer cantidadFragmentos,
    boolean indexable,
    String indexableMotivo
) {

    // seAbreEnNavegador: PDF e imagenes se pueden mostrar sin descargarlas.
    public record ArchivoResponse(String nombreOriginal, String extension, long tamanioKb, boolean seAbreEnNavegador) {
    }

    public record EnlaceResponse(String url, String dominio, Integer duracionMin) {
    }

    public static MaterialResponse de(Material material) {
        ArchivoMaterial archivo = material.getArchivo();
        EnlaceMaterial enlace = material.getEnlace();
        // Un archivo sin estado es anterior al corpus: se muestra como fuera del corpus.
        EstadoIndexado estado = material.getIndexado() == null && archivo != null ? EstadoIndexado.SIN_INDEXAR : material.getIndexado();
        // Solo se pueden agregar al corpus los archivos con texto extraible; si no, se explica por que.
        boolean indexable = archivo != null && ExtensionesPermitidas.esIndexable(archivo.getExtension());
        String motivoNoIndexable = indexable ? null
            : archivo == null ? "Los videos y enlaces no tienen texto que se pueda agregar a la biblioteca"
            : "No se puede agregar a la biblioteca un archivo ." + archivo.getExtension() + ": solo " + ExtensionesPermitidas.indexablesLegible();
        return new MaterialResponse(
            material.getId(),
            material.getMateriaId(),
            material.getUnidadId(),
            material.getTipo().name(),
            material.getTitulo(),
            ZonaHoraria.aLocal(material.getFechaCarga()),
            material.getTags(),
            archivo == null ? null : new ArchivoResponse(archivo.getNombreOriginal(), archivo.getExtension(),
                archivo.getTamanioKb(), ExtensionesPermitidas.seAbreEnNavegador(archivo.getExtension())),
            enlace == null ? null : new EnlaceResponse(enlace.getUrl(), enlace.getDominio(), enlace.getDuracionMin()),
            estado == null ? null : estado.name(),
            material.getMotivoIndexado(),
            material.getCantidadFragmentos(),
            indexable,
            motivoNoIndexable
        );
    }
}
