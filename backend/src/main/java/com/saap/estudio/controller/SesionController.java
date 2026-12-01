package com.saap.estudio.controller;

import com.saap.estudio.dto.FinalizarSesionRequest;
import com.saap.estudio.dto.IniciarSesionRequest;
import com.saap.estudio.dto.ManualSesionRequest;
import com.saap.estudio.dto.SesionResponse;
import com.saap.estudio.dto.ValorarSesionRequest;
import com.saap.estudio.service.SesionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// CU-07: sesiones de estudio (cronometro, pomodoro, registro manual e historial).
@RestController
@RequestMapping("/api/sesiones")
public class SesionController {

    private final SesionService sesionService;

    public SesionController(SesionService sesionService) {
        this.sesionService = sesionService;
    }

    @PostMapping("/iniciar")
    public ResponseEntity<SesionResponse> iniciar(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody IniciarSesionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sesionService.iniciar(usuarioId, request));
    }

    @PutMapping("/{id}/finalizar")
    public SesionResponse finalizar(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody FinalizarSesionRequest request
    ) {
        return sesionService.finalizar(usuarioId, id, request);
    }

    @PutMapping("/{id}/pausar")
    public SesionResponse pausar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return sesionService.pausar(usuarioId, id);
    }

    @PutMapping("/{id}/reanudar")
    public SesionResponse reanudar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return sesionService.reanudar(usuarioId, id);
    }

    // Deshace una interrupcion reciente: la sesion vuelve a estar en curso.
    @PutMapping("/{id}/retomar")
    public SesionResponse retomar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return sesionService.retomar(usuarioId, id);
    }

    @PutMapping("/{id}/valorar")
    public SesionResponse valorar(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @Valid @RequestBody ValorarSesionRequest request
    ) {
        return sesionService.valorar(usuarioId, id, request);
    }

    @PostMapping("/manual")
    public ResponseEntity<SesionResponse> registrarManual(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody ManualSesionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sesionService.registrarManual(usuarioId, request));
    }

    @GetMapping
    public List<SesionResponse> listar(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(required = false) Integer materiaId
    ) {
        return sesionService.listar(usuarioId, materiaId);
    }

    // 204 si no hay ninguna sesion en curso.
    @GetMapping("/en-curso")
    public ResponseEntity<SesionResponse> obtenerEnCurso(@AuthenticationPrincipal Integer usuarioId) {
        return sesionService.obtenerEnCurso(usuarioId)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
