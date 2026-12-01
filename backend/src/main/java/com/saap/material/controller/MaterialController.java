package com.saap.material.controller;

import com.saap.material.dto.MaterialResponse;
import com.saap.material.model.TipoMaterial;
import com.saap.material.rag.IndexadorMaterial;
import com.saap.material.service.MaterialService;
import com.saap.material.service.MaterialService.ArchivoParaServir;
import com.saap.material.service.MaterialService.SolicitudMaterial;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

// CU-08: material de estudio (archivos, videos y enlaces) asociado a una materia y, opcionalmente, a una unidad.
@RestController
@RequestMapping("/api/materiales")
public class MaterialController {

    private static final Logger log = LoggerFactory.getLogger(MaterialController.class);

    private final MaterialService materialService;
    private final IndexadorMaterial indexador;

    public MaterialController(MaterialService materialService, IndexadorMaterial indexador) {
        this.materialService = materialService;
        this.indexador = indexador;
    }

    // Formulario multipart. Todos los campos son opcionales para el framework: las validaciones
    // (y sus mensajes) estan en el servicio.
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MaterialResponse> crear(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(required = false) Integer materiaId,
        @RequestParam(required = false) Integer unidadId,
        @RequestParam(required = false) String tipo,
        @RequestParam(required = false) String titulo,
        @RequestParam(required = false) String tags,
        @RequestParam(required = false) String url,
        @RequestParam(required = false) Integer duracionMin,
        @RequestParam(name = "archivo", required = false) MultipartFile archivo,
        @RequestParam(defaultValue = "false") boolean agregarAlCorpus
    ) {
        SolicitudMaterial solicitud = new SolicitudMaterial(materiaId, unidadId, tipo, titulo, tags, url, duracionMin);
        MaterialResponse creado = materialService.crear(usuarioId, solicitud, archivo);
        // Subir solo guarda el material. Si el estudiante marco "Agregar al corpus de conocimiento", se
        // agrega DESPUES de guardarlo y sin hacer fallar la subida: si el indexado falla (sin API key,
        // Qdrant caido, formato que no se lee...) el material queda guardado y se puede agregar despues.
        if (agregarAlCorpus && TipoMaterial.ARCHIVO.name().equals(creado.tipo())) {
            try {
                creado = indexador.agregarAlCorpus(usuarioId, creado.id());
            } catch (RuntimeException ex) {
                log.warn("El material {} se guardo pero no se pudo agregar al corpus: {}", creado.id(), ex.getMessage());
            }
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    // Corpus: agrega el material al corpus de conocimiento (extrae el texto, lo fragmenta, calcula los
    // embeddings y los guarda en Qdrant). Es idempotente y sirve tambien para reintentar tras un error.
    @PostMapping("/{id}/indexar")
    public MaterialResponse agregarAlCorpus(@AuthenticationPrincipal Integer usuarioId, @PathVariable String id) {
        return indexador.agregarAlCorpus(usuarioId, id);
    }

    // Corpus: quita el material del corpus. Conserva el archivo y el material; queda SIN_INDEXAR.
    @DeleteMapping("/{id}/indexar")
    public MaterialResponse quitarDelCorpus(@AuthenticationPrincipal Integer usuarioId, @PathVariable String id) {
        return indexador.quitarDelCorpus(usuarioId, id);
    }

    @GetMapping
    public List<MaterialResponse> listar(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(required = false) Integer materiaId,
        @RequestParam(required = false) Integer unidadId,
        @RequestParam(required = false) String q
    ) {
        return materialService.listar(usuarioId, materiaId, unidadId, q);
    }

    // Entrega el archivo. Los PDF y las imagenes se muestran en el navegador (inline);
    // el resto, o si se pide descargar, se entregan como descarga (attachment).
    @GetMapping("/{id}/archivo")
    public ResponseEntity<Resource> archivo(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable String id,
        @RequestParam(defaultValue = "false") boolean descargar
    ) {
        ArchivoParaServir archivo = materialService.abrirArchivo(usuarioId, id);
        boolean enNavegador = archivo.seAbreEnNavegador() && !descargar;
        ContentDisposition disposicion = (enNavegador ? ContentDisposition.inline() : ContentDisposition.attachment())
            .filename(archivo.nombreOriginal(), StandardCharsets.UTF_8)
            .build();
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(archivo.mimeType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, disposicion.toString())
            .body(new FileSystemResource(archivo.ruta()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@AuthenticationPrincipal Integer usuarioId, @PathVariable String id) {
        materialService.eliminar(usuarioId, id);
        return ResponseEntity.noContent().build();
    }
}
