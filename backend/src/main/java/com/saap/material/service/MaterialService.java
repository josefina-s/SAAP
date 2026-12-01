package com.saap.material.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.excepcion.UnidadNoEncontradaException;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.material.dto.MaterialResponse;
import com.saap.material.excepcion.ArchivoDemasiadoGrandeException;
import com.saap.material.excepcion.ArchivoNoPermitidoException;
import com.saap.material.excepcion.MaterialNoEncontradoException;
import com.saap.material.excepcion.SolicitudMaterialInvalidaException;
import com.saap.material.excepcion.UrlInvalidaException;
import com.saap.material.model.ArchivoMaterial;
import com.saap.material.model.EnlaceMaterial;
import com.saap.material.model.ExtensionesPermitidas;
import com.saap.material.model.Material;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.TipoMaterial;
import com.saap.material.rag.AlmacenVectorial;
import com.saap.material.repository.MaterialRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// CU-08: carga, busqueda, apertura y borrado del material de estudio. La metadata va a
// MongoDB y el archivo a la carpeta de uploads. Toda operacion se filtra por el usuario
// autenticado: nadie ve ni toca el material de otro estudiante.
@Service
public class MaterialService {

    private static final int TITULO_MAXIMO = 200;
    private static final int TAGS_MAXIMO = 10;
    private static final int TAG_LARGO_MAXIMO = 30;
    private static final int URL_LARGO_MAXIMO = 2000;
    private static final int DURACION_MAXIMA_MIN = 10_000;

    // Lo que hace falta para servir un archivo: donde esta y con que nombre y tipo se entrega.
    public record ArchivoParaServir(Path ruta, String nombreOriginal, String mimeType, boolean seAbreEnNavegador) {
    }

    // Los datos de un material nuevo tal como llegan del formulario (todo opcional hasta validarlo).
    public record SolicitudMaterial(Integer materiaId, Integer unidadId, String tipo, String titulo, String tags,
                                    String url, Integer duracionMin) {
    }

    private final MaterialRepository materialRepository;
    private final MateriaRepository materiaRepository;
    private final AlmacenVectorial almacenVectorial;
    private final AlmacenArchivos almacen;
    private final Clock reloj;
    private final int maximoMb;

    public MaterialService(
        MaterialRepository materialRepository,
        MateriaRepository materiaRepository,
        AlmacenVectorial almacenVectorial,
        AlmacenArchivos almacen,
        Clock reloj,
        @Value("${saap.material.tamanio-maximo-mb:25}") int maximoMb
    ) {
        this.materialRepository = materialRepository;
        this.materiaRepository = materiaRepository;
        this.almacenVectorial = almacenVectorial;
        this.almacen = almacen;
        this.reloj = reloj;
        this.maximoMb = maximoMb;
    }

    // ---- Alta -------------------------------------------------------------------------------

    // Transaccion de solo lectura: se consultan la materia y sus unidades (carga diferida de JPA).
    // Lo que se guarda en MongoDB y en disco no forma parte de esta transaccion.
    @Transactional(readOnly = true)
    public MaterialResponse crear(Integer usuarioId, SolicitudMaterial solicitud, MultipartFile archivo) {
        if (solicitud.materiaId() == null) {
            throw new SolicitudMaterialInvalidaException("Falta indicar la materia");
        }
        Materia materia = materiaRepository.findByIdAndUsuarioId(solicitud.materiaId(), usuarioId)
            .orElseThrow(() -> new MateriaNoEncontradaException(solicitud.materiaId()));
        verificarUnidad(materia, solicitud.unidadId());
        TipoMaterial tipo = leerTipo(solicitud.tipo());
        List<String> tags = leerTags(solicitud.tags());

        Material material = tipo == TipoMaterial.ARCHIVO
            ? armarArchivo(usuarioId, materia, solicitud, tipo, tags, archivo)
            : armarEnlace(usuarioId, solicitud, tipo, tags);

        try {
            return MaterialResponse.de(materialRepository.save(material));
        } catch (RuntimeException ex) {
            // Si no se pudo guardar la metadata, no se deja el archivo huerfano en el disco.
            if (material.getArchivo() != null) {
                almacen.borrar(material.getArchivo().getRuta());
            }
            throw ex;
        }
    }

    private Material armarArchivo(Integer usuarioId, Materia materia, SolicitudMaterial solicitud, TipoMaterial tipo,
                                  List<String> tags, MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw new SolicitudMaterialInvalidaException("Falta elegir el archivo");
        }
        if (archivo.getSize() > maximoMb * 1024L * 1024L) {
            throw new ArchivoDemasiadoGrandeException(maximoMb);
        }
        String nombreOriginal = limpiarNombre(archivo.getOriginalFilename());
        String extension = ExtensionesPermitidas.extensionDe(nombreOriginal);
        if (!ExtensionesPermitidas.esPermitida(extension)) {
            throw new ArchivoNoPermitidoException(extension, ExtensionesPermitidas.listaLegible());
        }
        // Sin titulo, se usa el nombre del archivo.
        String titulo = tituloOpcional(solicitud.titulo(), nombreOriginal.substring(0, nombreOriginal.length() - extension.length() - 1));

        String ruta = almacen.guardar(usuarioId, materia.getId(), archivo, extension);
        Material material = nuevoMaterial(usuarioId, solicitud, tipo, titulo, tags);
        material.setArchivo(new ArchivoMaterial(nombreOriginal, extension, ExtensionesPermitidas.mimeDe(extension),
            Math.max(1, (archivo.getSize() + 1023) / 1024), ruta));
        // Corpus: subir solo guarda el archivo. El estudiante decide despues si lo agrega al corpus de conocimiento.
        material.marcarIndexado(EstadoIndexado.SIN_INDEXAR, null, null);
        return material;
    }

    private Material armarEnlace(Integer usuarioId, SolicitudMaterial solicitud, TipoMaterial tipo, List<String> tags) {
        if (solicitud.titulo() == null || solicitud.titulo().isBlank()) {
            throw new SolicitudMaterialInvalidaException("El titulo es obligatorio");
        }
        URI uri = leerUrl(solicitud.url());
        Integer duracion = null;
        if (tipo == TipoMaterial.VIDEO && solicitud.duracionMin() != null) {
            if (solicitud.duracionMin() < 1 || solicitud.duracionMin() > DURACION_MAXIMA_MIN) {
                throw new SolicitudMaterialInvalidaException("La duracion del video debe estar entre 1 y " + DURACION_MAXIMA_MIN + " minutos");
            }
            duracion = solicitud.duracionMin();
        }
        Material material = nuevoMaterial(usuarioId, solicitud, tipo, tituloOpcional(solicitud.titulo(), null), tags);
        String dominio = uri.getHost().startsWith("www.") ? uri.getHost().substring(4) : uri.getHost();
        material.setEnlace(new EnlaceMaterial(uri.toString(), dominio, duracion));
        return material;
    }

    private Material nuevoMaterial(Integer usuarioId, SolicitudMaterial solicitud, TipoMaterial tipo, String titulo, List<String> tags) {
        return new Material(usuarioId, solicitud.materiaId(), solicitud.unidadId(), tipo, titulo, LocalDateTime.now(reloj), tags);
    }

    // ---- Consulta ----------------------------------------------------------------------------

    // Material del usuario, filtrable por materia, unidad y texto. La busqueda ignora mayusculas
    // y acentos y mira el titulo, las etiquetas y el nombre del archivo.
    public List<MaterialResponse> listar(Integer usuarioId, Integer materiaId, Integer unidadId, String texto) {
        List<Material> materiales = materiaId == null
            ? materialRepository.findByUsuarioIdOrderByFechaCargaDesc(usuarioId)
            : materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(usuarioId, materiaId);
        String buscado = texto == null ? "" : normalizar(texto.trim());

        return materiales.stream()
            .filter(m -> unidadId == null || unidadId.equals(m.getUnidadId()))
            .filter(m -> buscado.isEmpty() || coincide(m, buscado))
            .map(MaterialResponse::de)
            .toList();
    }

    private boolean coincide(Material material, String buscado) {
        if (normalizar(material.getTitulo()).contains(buscado)) {
            return true;
        }
        if (material.getTags().stream().anyMatch(tag -> normalizar(tag).contains(buscado))) {
            return true;
        }
        return material.getArchivo() != null && normalizar(material.getArchivo().getNombreOriginal()).contains(buscado);
    }

    // Donde esta el archivo de un material, para que el controlador lo entregue.
    public ArchivoParaServir abrirArchivo(Integer usuarioId, String materialId) {
        Material material = buscarDeUsuario(usuarioId, materialId);
        if (material.getArchivo() == null) {
            throw new SolicitudMaterialInvalidaException("Este material es un enlace: no tiene archivo para abrir");
        }
        ArchivoMaterial archivo = material.getArchivo();
        Path ruta = almacen.ubicar(archivo.getRuta());
        if (ruta == null) {
            throw new MaterialNoEncontradoException(materialId, "el archivo ya no esta en el disco");
        }
        return new ArchivoParaServir(ruta, archivo.getNombreOriginal(), archivo.getMimeType(),
            ExtensionesPermitidas.seAbreEnNavegador(archivo.getExtension()));
    }

    // ---- Baja --------------------------------------------------------------------------------

    public void eliminar(Integer usuarioId, String materialId) {
        borrar(buscarDeUsuario(usuarioId, materialId));
    }

    // Al borrar una materia se borra tambien su material (Mongo no lo hace solo: ver docs/04).
    public void eliminarDeMateria(Integer usuarioId, Integer materiaId) {
        materialRepository.findByUsuarioIdAndMateriaIdOrderByFechaCargaDesc(usuarioId, materiaId).forEach(this::borrar);
    }

    // Al borrar una unidad se borra tambien el material que estaba asociado a ella.
    public void eliminarDeUnidad(Integer usuarioId, Integer materiaId, Integer unidadId) {
        materialRepository.findByUsuarioIdAndMateriaIdAndUnidadId(usuarioId, materiaId, unidadId).forEach(this::borrar);
    }

    private void borrar(Material material) {
        materialRepository.delete(material);
        // Corpus: sus fragmentos ya no tienen sentido (y el agente no debe citar un material borrado).
        almacenVectorial.borrarDeMaterial(material.getUsuarioId(), material.getId());
        if (material.getArchivo() != null) {
            almacen.borrar(material.getArchivo().getRuta());
        }
    }

    // ---- Validaciones y ayudas -----------------------------------------------------------------

    private Material buscarDeUsuario(Integer usuarioId, String materialId) {
        return materialRepository.findByIdAndUsuarioId(materialId, usuarioId)
            .orElseThrow(() -> new MaterialNoEncontradoException(materialId));
    }

    // La unidad tiene que ser de esa materia.
    private void verificarUnidad(Materia materia, Integer unidadId) {
        if (unidadId == null) {
            return;
        }
        boolean existe = materia.getUnidades().stream().map(Unidad::getId).anyMatch(unidadId::equals);
        if (!existe) {
            throw new UnidadNoEncontradaException(unidadId);
        }
    }

    private TipoMaterial leerTipo(String texto) {
        try {
            return TipoMaterial.valueOf(texto == null ? "" : texto.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new SolicitudMaterialInvalidaException("El tipo de material debe ser ARCHIVO, VIDEO o ENLACE");
        }
    }

    // Etiquetas separadas por coma: se pasan a minusculas y se quitan las repetidas.
    private List<String> leerTags(String texto) {
        if (texto == null || texto.isBlank()) {
            return new ArrayList<>();
        }
        Set<String> tags = new LinkedHashSet<>();
        for (String tag : texto.split(",")) {
            String limpio = tag.trim().toLowerCase(Locale.ROOT);
            if (limpio.isEmpty()) {
                continue;
            }
            if (limpio.length() > TAG_LARGO_MAXIMO) {
                throw new SolicitudMaterialInvalidaException("Cada etiqueta puede tener hasta " + TAG_LARGO_MAXIMO + " caracteres");
            }
            tags.add(limpio);
        }
        if (tags.size() > TAGS_MAXIMO) {
            throw new SolicitudMaterialInvalidaException("Se admiten hasta " + TAGS_MAXIMO + " etiquetas");
        }
        return new ArrayList<>(tags);
    }

    private String tituloOpcional(String titulo, String porDefecto) {
        String limpio = titulo == null || titulo.isBlank() ? porDefecto : titulo.trim();
        if (limpio == null || limpio.isBlank()) {
            throw new SolicitudMaterialInvalidaException("El titulo es obligatorio");
        }
        if (limpio.length() > TITULO_MAXIMO) {
            throw new SolicitudMaterialInvalidaException("El titulo puede tener hasta " + TITULO_MAXIMO + " caracteres");
        }
        return limpio;
    }

    // Solo se admiten direcciones http o https con un sitio. Un "javascript:..." o un texto suelto se rechazan.
    private URI leerUrl(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new UrlInvalidaException("falta la direccion");
        }
        String limpia = texto.trim();
        if (limpia.length() > URL_LARGO_MAXIMO) {
            throw new UrlInvalidaException("es demasiado larga");
        }
        try {
            URI uri = new URI(limpia);
            String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!esquema.equals("http") && !esquema.equals("https")) {
                throw new UrlInvalidaException("tiene que empezar con http:// o https://");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new UrlInvalidaException("no indica el sitio");
            }
            return uri;
        } catch (URISyntaxException ex) {
            throw new UrlInvalidaException("tiene un formato incorrecto");
        }
    }

    // Se queda solo con el nombre (sin carpetas, venga con "/" o con "\").
    private String limpiarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return "archivo";
        }
        String soloNombre = nombre.substring(Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\')) + 1).trim();
        return soloNombre.isEmpty() ? "archivo" : soloNombre;
    }

    // Minusculas y sin acentos: "Recursión" y "recursion" son lo mismo para buscar.
    private String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
