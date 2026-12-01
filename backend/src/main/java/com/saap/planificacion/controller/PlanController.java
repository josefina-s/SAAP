package com.saap.planificacion.controller;

import com.saap.planificacion.dto.EventoPlanRequest;
import com.saap.planificacion.dto.PlanRequest;
import com.saap.planificacion.dto.PlanResponse;
import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.ReplanificacionResponse;
import com.saap.planificacion.service.PlanService;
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
import com.saap.planificacion.dto.ReplanificacionHistorialResponse;
import com.saap.planificacion.dto.VerificacionDesvioResponse;
import com.saap.planificacion.service.ReplanificacionAutomaticaService;
import com.saap.planificacion.model.MotivoReplanificacion;
import com.saap.planificacion.model.OrigenReplanificacion;
import com.saap.planificacion.dto.ProgresoResponse;
import com.saap.planificacion.progreso.ProgresoService;
import java.util.List;
import org.springframework.web.bind.annotation.RestController;

// CU-03 (generar y confirmar el plan) y CU-04 (replanificar ante un evento).
@RestController
@RequestMapping("/api/planes")
public class PlanController {

    private final PlanService planService;
    private final ReplanificacionAutomaticaService replanificacionAutomatica;
    private final ProgresoService progresoService;

    public PlanController(PlanService planService, ReplanificacionAutomaticaService replanificacionAutomatica,
                          ProgresoService progresoService) {
        this.planService = planService;
        this.replanificacionAutomatica = replanificacionAutomatica;
        this.progresoService = progresoService;
    }

    @PostMapping("/generar")
    public PropuestaPlanResponse generar(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody PlanRequest request
    ) {
        return planService.generar(usuarioId, request);
    }

    @PostMapping("/confirmar")
    public ResponseEntity<PlanResponse> confirmar(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody PlanRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(planService.confirmar(usuarioId, request));
    }

    @GetMapping("/activo")
    public PlanResponse obtenerActivo(@AuthenticationPrincipal Integer usuarioId) {
        return planService.obtenerActivo(usuarioId);
    }

    @PostMapping("/eventos")
    public ReplanificacionResponse proponerReplanificacion(
        @AuthenticationPrincipal Integer usuarioId,
        @Valid @RequestBody EventoPlanRequest request
    ) {
        return planService.proponerReplanificacion(usuarioId, request);
    }

    // ?motivo= (opcional): por que se replanifica, para el historial. Sin valor: SOLICITUD_USUARIO.
    // Devuelve el plan tal como quedo aplicado (puede diferir de la propuesta que vio el estudiante, R9).
    @PutMapping("/{id}/actualizar")
    public PlanResponse actualizar(
        @AuthenticationPrincipal Integer usuarioId,
        @PathVariable Integer id,
        @RequestParam(required = false) String motivo
    ) {
        return planService.actualizar(usuarioId, id, OrigenReplanificacion.MANUAL, MotivoReplanificacion.de(motivo));
    }

    // Borrado logico: el plan pasa a DESCARTADO y se conserva el historial de estudio.
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        planService.eliminar(usuarioId, id);
        return ResponseEntity.noContent().build();
    }

    // Corre el barrido de vencidas y la evaluacion del desvio solo para el usuario autenticado. El frontend
    // lo llama al abrir Inicio y Plan (cubre el caso de que el backend estuviera apagado a la hora del
    // scheduler). Es un POST porque puede cambiar el plan: ningun GET tiene efectos secundarios.
    @PostMapping("/verificar-desvio")
    public VerificacionDesvioResponse verificarDesvio(@AuthenticationPrincipal Integer usuarioId) {
        ReplanificacionAutomaticaService.Resultado resultado = replanificacionAutomatica.verificar(usuarioId);
        return new VerificacionDesvioResponse(resultado.replanificado(), resultado.resumen());
    }

    @GetMapping("/{id}/replanificaciones")
    public List<ReplanificacionHistorialResponse> replanificaciones(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return planService.listarReplanificaciones(usuarioId, id);
    }

    // Pantalla "Progreso del plan": solo lectura. Un plan de otro usuario responde 404.
    @GetMapping("/{id}/progreso")
    public ProgresoResponse progreso(@AuthenticationPrincipal Integer usuarioId, @PathVariable Integer id) {
        return progresoService.obtener(usuarioId, id);
    }
}
