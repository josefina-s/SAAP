package com.saap.agente.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.saap.agente.model.Alerta;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// El proceso programado del seguimiento (CU-06): sigue con los demas si falla con uno y deja un resumen en el log.
class SeguimientoSchedulerTest {

    private Alerta alerta() {
        return new Alerta(1, 7, LocalDateTime.of(2026, 11, 17, 20, 0), "mensaje", "sugerencia", false, "SESIONES_VENCIDAS:7:3");
    }

    @Test
    void unaFallaConUnUsuarioNoFrenaALosDemas() {
        SeguimientoService servicio = mock(SeguimientoService.class);
        when(servicio.usuariosConPlanActivo()).thenReturn(List.of(1, 2));
        when(servicio.evaluar(1)).thenThrow(new IllegalStateException("fallo inesperado"));
        when(servicio.evaluar(2)).thenReturn(List.of(alerta()));

        new SeguimientoScheduler(servicio).evaluarATodos();

        verify(servicio).evaluar(2);
    }

    @Test
    void cadaVueltaDejaEnElLogUnResumenConLosContadores() {
        SeguimientoService servicio = mock(SeguimientoService.class);
        when(servicio.usuariosConPlanActivo()).thenReturn(List.of(1, 2));
        when(servicio.evaluar(1)).thenThrow(new IllegalStateException("fallo inesperado"));
        when(servicio.evaluar(2)).thenReturn(List.of(alerta()));
        Logger logger = (Logger) LoggerFactory.getLogger(SeguimientoScheduler.class);
        ListAppender<ILoggingEvent> registro = new ListAppender<>();
        registro.start();
        logger.addAppender(registro);

        try {
            new SeguimientoScheduler(servicio).evaluarATodos();
        } finally {
            logger.detachAppender(registro);
        }

        List<String> infos = registro.list.stream().filter(e -> e.getLevel() == Level.INFO).map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(infos).hasSize(1);
        assertThat(infos.get(0)).startsWith("Seguimiento evaluado:")
            .contains("2 usuarios").contains("1 alertas nuevas o mejoradas").contains("1 con error").contains(" ms");
    }
}
