package com.saap.metricas.controller;

import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

// CU-09: dashboard de cumplimiento y metricas (solo lectura).
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    // Las fechas van en formato AAAA-MM-DD. Sin ellas, se usan los ultimos 30 dias.
    @GetMapping
    public DashboardResponse obtener(
        @AuthenticationPrincipal Integer usuarioId,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
        @RequestParam(required = false) Integer materiaId
    ) {
        return dashboardService.obtener(usuarioId, desde, hasta, materiaId);
    }
}
