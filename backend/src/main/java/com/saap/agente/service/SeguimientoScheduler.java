package com.saap.agente.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// El proceso programado del agente de seguimiento (CU-06): cada cierto tiempo (cron en
// application.yml, por defecto cada hora) evalua a todos los estudiantes con plan activo.
// Si falla con uno, sigue con los demas. Se puede apagar con saap.seguimiento.habilitado=false.
@Component
@ConditionalOnProperty(name = "saap.seguimiento.habilitado", havingValue = "true", matchIfMissing = true)
public class SeguimientoScheduler {

    private static final Logger log = LoggerFactory.getLogger(SeguimientoScheduler.class);

    private final SeguimientoService seguimientoService;

    @Value("${saap.seguimiento.cron:0 0 * * * *}")
    private String cron;

    public SeguimientoScheduler(SeguimientoService seguimientoService) {
        this.seguimientoService = seguimientoService;
    }

    // Al arrancar el backend se deja escrito cuando va a correr: no corre al arrancar, sino en la proxima
    // vuelta del cron.
    @EventListener(ApplicationReadyEvent.class)
    public void avisarCuandoCorre(ApplicationReadyEvent evento) {
        log.info("Seguimiento de alertas programado (cron '{}', hora de Buenos Aires): no corre al arrancar, sino en la proxima vuelta", cron);
    }

    @Scheduled(cron = "${saap.seguimiento.cron:0 0 * * * *}", zone = "America/Argentina/Buenos_Aires")
    public void evaluarATodos() {
        long inicio = System.nanoTime();
        int usuarios = 0;
        int conError = 0;
        int alertas = 0;
        for (Integer usuarioId : seguimientoService.usuariosConPlanActivo()) {
            usuarios++;
            try {
                alertas += seguimientoService.evaluar(usuarioId).size();
            } catch (RuntimeException ex) {
                conError++;
                log.warn("No se pudo evaluar el seguimiento del usuario {}: {}", usuarioId, ex.getMessage());
            }
        }
        try {
            alertas += seguimientoService.reintentarExplicaciones();
        } catch (RuntimeException ex) {
            log.warn("No se pudieron reintentar las explicaciones de las alertas: {}", ex.getMessage());
        }
        log.info("Seguimiento evaluado: {} usuarios, {} alertas nuevas o mejoradas, {} con error ({} ms)",
            usuarios, alertas, conError, (System.nanoTime() - inicio) / 1_000_000);
    }
}
