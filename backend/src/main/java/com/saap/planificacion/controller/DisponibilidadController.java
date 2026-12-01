package com.saap.planificacion.controller;

import com.saap.planificacion.dto.BloqueDisponibilidadResponse;
import com.saap.planificacion.dto.BloqueRecurrenteRequest;
import com.saap.planificacion.dto.ExcepcionDisponibilidadRequest;
import com.saap.planificacion.service.DisponibilidadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// CU-02: disponibilidad horaria (bloques recurrentes de la semana tipo y
// excepciones puntuales).
@RestController
@RequestMapping("/api/disponibilidad")
public class DisponibilidadController {

    private final DisponibilidadService disponibilidadService;

    public DisponibilidadController(DisponibilidadService disponibilidadService) {
        this.disponibilidadService = disponibilidadService;
    }

    @PostMapping
    public ResponseEntity<BloqueDisponibilidadResponse> agregarRecurrente(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody BloqueRecurrenteRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(disponibilidadService.agregarRecurrente(usuarioId, request));
    }

    @PostMapping("/excepciones")
    public ResponseEntity<BloqueDisponibilidadResponse> agregarExcepcion(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody ExcepcionDisponibilidadRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(disponibilidadService.agregarExcepcion(usuarioId, request));
    }

    @GetMapping
    public List<BloqueDisponibilidadResponse> listar(@AuthenticationPrincipal Integer usuarioId) {
        return disponibilidadService.listar(usuarioId);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        disponibilidadService.eliminar(usuarioId, id);
        return ResponseEntity.noContent().build();
    }
}
