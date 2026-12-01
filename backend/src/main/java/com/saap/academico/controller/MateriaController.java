package com.saap.academico.controller;

import com.saap.academico.dto.EvaluacionRequest;
import com.saap.academico.dto.FechaEvaluacionRequest;
import com.saap.academico.dto.HorasUnidadRequest;
import com.saap.academico.dto.MateriaRequest;
import com.saap.academico.dto.MateriaResponse;
import com.saap.academico.dto.NotaEvaluacionRequest;
import com.saap.academico.dto.NotaFinalRequest;
import com.saap.academico.dto.NuevaUnidadRequest;
import com.saap.academico.dto.ProgresoUnidadRequest;
import com.saap.academico.service.MateriaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// CU-02: alta de materias con unidades y evaluaciones, consulta, edicion,
// archivado y cierre con nota final.
@RestController
@RequestMapping("/api/materias")
public class MateriaController {

    private final MateriaService materiaService;

    public MateriaController(MateriaService materiaService) {
        this.materiaService = materiaService;
    }

    @PostMapping
    public ResponseEntity<MateriaResponse> crear(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody MateriaRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(materiaService.crear(usuarioId, request));
    }

    @GetMapping
    public List<MateriaResponse> listar(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(defaultValue = "false") boolean incluirArchivadas
    ) {
        return materiaService.listar(usuarioId, incluirArchivadas);
    }

    @GetMapping("/{id}")
    public MateriaResponse obtener(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return materiaService.obtener(usuarioId, id);
    }

    @PutMapping("/{id}")
    public MateriaResponse actualizar(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody MateriaRequest request
    ) {
        return materiaService.actualizar(usuarioId, id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        materiaService.eliminar(usuarioId, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/archivar")
    public MateriaResponse archivar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return materiaService.archivar(usuarioId, id);
    }

    @PostMapping("/{id}/unidades")
    public ResponseEntity<MateriaResponse> agregarUnidad(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody NuevaUnidadRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(materiaService.agregarUnidad(usuarioId, id, request));
    }

    @PostMapping("/{id}/evaluaciones")
    public ResponseEntity<MateriaResponse> agregarEvaluacion(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody EvaluacionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(materiaService.agregarEvaluacion(usuarioId, id, request));
    }

    // Borra la unidad y su material asociado (ver MateriaService.eliminarUnidad).
    @DeleteMapping("/{id}/unidades/{unidadId}")
    public MateriaResponse eliminarUnidad(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer unidadId
    ) {
        return materiaService.eliminarUnidad(usuarioId, id, unidadId);
    }

    // Horas estimadas de la unidad (opcional; vacio las borra).
    @PutMapping("/{id}/unidades/{unidadId}/horas")
    public MateriaResponse actualizarHorasUnidad(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer unidadId,
        @Valid @RequestBody HorasUnidadRequest request
    ) {
        return materiaService.actualizarHorasUnidad(usuarioId, id, unidadId, request);
    }

    @PutMapping("/{id}/unidades/{unidadId}/progreso")
    public MateriaResponse actualizarProgresoUnidad(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer unidadId,
        @Valid @RequestBody ProgresoUnidadRequest request
    ) {
        return materiaService.actualizarProgresoUnidad(usuarioId, id, unidadId, request);
    }

    @PutMapping("/{id}/evaluaciones/{evaluacionId}/fecha")
    public MateriaResponse actualizarFechaEvaluacion(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer evaluacionId,
        @Valid @RequestBody FechaEvaluacionRequest request
    ) {
        return materiaService.actualizarFechaEvaluacion(usuarioId, id, evaluacionId, request);
    }

    @DeleteMapping("/{id}/evaluaciones/{evaluacionId}")
    public MateriaResponse eliminarEvaluacion(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer evaluacionId
    ) {
        return materiaService.eliminarEvaluacion(usuarioId, id, evaluacionId);
    }

    @PutMapping("/{id}/evaluaciones/{evaluacionId}/nota")
    public MateriaResponse registrarNotaEvaluacion(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @PathVariable Integer evaluacionId,
        @Valid @RequestBody NotaEvaluacionRequest request
    ) {
        return materiaService.registrarNotaEvaluacion(usuarioId, id, evaluacionId, request);
    }

    @PutMapping("/{id}/nota-final")
    public MateriaResponse registrarNotaFinal(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody NotaFinalRequest request
    ) {
        return materiaService.registrarNotaFinal(usuarioId, id, request);
    }
}
