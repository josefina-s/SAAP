package com.saap.agente.service;

import com.saap.agente.dto.AlertaResponse;
import com.saap.agente.excepcion.AlertaNoEncontradaException;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// CU-06 (lado del estudiante): ver las alertas, marcarlas como leidas y pedir una
// evaluacion en el momento (ademas de la que hace el proceso programado).
@Service
public class AlertaService {

    private final AlertaRepository alertaRepository;
    private final SeguimientoService seguimientoService;

    public AlertaService(AlertaRepository alertaRepository, SeguimientoService seguimientoService) {
        this.alertaRepository = alertaRepository;
        this.seguimientoService = seguimientoService;
    }

    @Transactional(readOnly = true)
    public List<AlertaResponse> listar(Integer usuarioId) {
        return alertaRepository.findByUsuarioIdOrderByFechaDescIdDesc(usuarioId).stream().map(AlertaResponse::de).toList();
    }

    @Transactional
    public AlertaResponse marcarLeida(Integer usuarioId, Integer alertaId) {
        Alerta alerta = alertaRepository.findByIdAndUsuarioId(alertaId, usuarioId)
            .orElseThrow(() -> new AlertaNoEncontradaException(alertaId));
        alerta.marcarLeida();
        return AlertaResponse.de(alerta);
    }

    // Evalua ahora el plan del estudiante y devuelve las alertas nuevas.
    public List<AlertaResponse> evaluarAhora(Integer usuarioId) {
        return seguimientoService.evaluar(usuarioId).stream().map(AlertaResponse::de).toList();
    }
}
