package com.saap.planificacion.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// El proceso programado de la replanificacion automatica: cada hora (cron en application.yml, por
// defecto a las hh:30) recorre a los estudiantes con plan activo. Cada uno va en su propio
// try/catch y su propia transaccion (la hace ReplanificacionAutomaticaService), asi que una falla
// con uno no frena a los demas. Se apaga con saap.replanificacion-automatica.habilitada=false.
@Component
@ConditionalOnProperty(name = "saap.replanificacion-automatica.habilitada", havingValue = "true", matchIfMissing = true)
public class ReplanificacionScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReplanificacionScheduler.class);

    private final ReplanificacionAutomaticaService servicio;

    @Value("${saap.replanificacion-automatica.cron:0 30 * * * *}")
    private String cron;

    public ReplanificacionScheduler(ReplanificacionAutomaticaService servicio) {
        this.servicio = servicio;
    }

    // Al arrancar el backend se deja escrito cuando va a correr: no corre al arrancar, sino en la proxima
    // hora que marque el cron (por eso, tras un reinicio, el primer aviso puede tardar hasta una hora).
    @EventListener(ApplicationReadyEvent.class)
    public void avisarCuandoCorre(ApplicationReadyEvent evento) {
        log.info("Replanificacion automatica programada (cron '{}', hora de Buenos Aires): no corre al arrancar, sino en la proxima vuelta", cron);
    }

    @Scheduled(cron = "${saap.replanificacion-automatica.cron:0 30 * * * *}", zone = "America/Argentina/Buenos_Aires")
    public void verificarATodos() {
        long inicio = System.nanoTime();
        int usuarios = 0;
        int replanificados = 0;
        int conError = 0;
        for (Integer usuarioId : servicio.usuariosConPlanActivo()) {
            usuarios++;
            try {
                if (servicio.verificar(usuarioId).replanificado()) {
                    replanificados++;
                }
            } catch (RuntimeException ex) {
                conError++;
                log.warn("No se pudo verificar el desvio del plan del usuario {}: {}", usuarioId, ex.getMessage());
            }
        }
        log.info("Replanificacion automatica: {} usuarios, {} replanificados, {} con error ({} ms)",
            usuarios, replanificados, conError, (System.nanoTime() - inicio) / 1_000_000);
    }
}
