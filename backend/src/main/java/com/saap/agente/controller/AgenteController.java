package com.saap.agente.controller;

import com.saap.agente.dto.MensajeChatRequest;
import com.saap.agente.dto.MensajeHistorialResponse;
import com.saap.agente.dto.RespuestaChat;
import com.saap.agente.dto.ResumenResponse;
import com.saap.agente.ia.EstadoAgente;
import com.saap.agente.service.AgenteService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

// CU-05 (chat con el agente planificador) y CU-10 (resumen academico).
@RestController
@RequestMapping("/api/agente")
public class AgenteController {

    private final AgenteService agenteService;

    public AgenteController(AgenteService agenteService) {
        this.agenteService = agenteService;
    }

    @PostMapping("/chat")
    public RespuestaChat chat(@AuthenticationPrincipal Integer usuarioId, @Valid @RequestBody MensajeChatRequest request) {
        return agenteService.conversar(usuarioId, request);
    }

    // El estudiante acepta desde el chat una replanificacion propuesta: se aplica con origen ASISTENTE.
    @org.springframework.web.bind.annotation.PutMapping("/planes/{id}/actualizar")
    public com.saap.planificacion.dto.PlanResponse aplicarReplanificacion(
        @AuthenticationPrincipal Integer usuarioId, @org.springframework.web.bind.annotation.PathVariable Integer id
    ) {
        return agenteService.aplicarReplanificacion(usuarioId, id);
    }

    @GetMapping("/historial")
    public List<MensajeHistorialResponse> historial(@AuthenticationPrincipal Integer usuarioId) {
        return agenteService.historial(usuarioId);
    }

    @DeleteMapping("/historial")
    public ResponseEntity<Void> borrarHistorial(@AuthenticationPrincipal Integer usuarioId) {
        agenteService.borrarHistorial(usuarioId);
        return ResponseEntity.noContent().build();
    }

    // Sin fechas: los ultimos 30 dias.
    @GetMapping("/resumen")
    public ResumenResponse resumen(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta
    ) {
        return agenteService.resumen(usuarioId, desde, hasta);
    }

    // Que proveedor de IA esta activo y si esta listo para usarse.
    @GetMapping("/estado")
    public EstadoAgente estado() {
        return agenteService.estado();
    }
}
