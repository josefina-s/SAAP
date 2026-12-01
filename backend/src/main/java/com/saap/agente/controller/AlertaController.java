package com.saap.agente.controller;

import com.saap.agente.dto.AlertaResponse;
import com.saap.agente.service.AlertaService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// CU-06: alertas del agente de seguimiento.
@RestController
@RequestMapping("/api/alertas")
public class AlertaController {

    private final AlertaService alertaService;

    public AlertaController(AlertaService alertaService) {
        this.alertaService = alertaService;
    }

    @GetMapping
    public List<AlertaResponse> listar(@AuthenticationPrincipal Integer usuarioId) {
        return alertaService.listar(usuarioId);
    }

    @PutMapping("/{id}/leida")
    public AlertaResponse marcarLeida(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return alertaService.marcarLeida(usuarioId, id);
    }

    // Revisa ahora el avance del plan (ademas de la revision programada) y devuelve las alertas nuevas.
    @PostMapping("/evaluar")
    public List<AlertaResponse> evaluar(@AuthenticationPrincipal Integer usuarioId) {
        return alertaService.evaluarAhora(usuarioId);
    }
}
