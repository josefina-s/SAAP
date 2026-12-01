package com.saap.planificacion.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// El proceso programado de la replanificacion automatica (Fase B, paso 3.4).
class ReplanificacionSchedulerTest {

    @Test
    void unaFallaConUnUsuarioNoFrenaALosDemas() {
        ReplanificacionAutomaticaService servicio = mock(ReplanificacionAutomaticaService.class);
        when(servicio.usuariosConPlanActivo()).thenReturn(List.of(1, 2, 3));
        when(servicio.verificar(1)).thenThrow(new IllegalStateException("fallo inesperado"));
        when(servicio.verificar(2)).thenThrow(new ObjectOptimisticLockingFailureException("PlanEstudio", 7));

        new ReplanificacionScheduler(servicio).verificarATodos();

        verify(servicio).verificar(1);
        verify(servicio).verificar(2);
        verify(servicio).verificar(3);
    }

    // Lo que queda en el log de cada vuelta: cuantos usuarios, cuantos se replanificaron y cuantos fallaron.
    @Test
    void cadaVueltaDejaEnElLogUnResumenConLosContadores() {
        ReplanificacionAutomaticaService servicio = mock(ReplanificacionAutomaticaService.class);
        when(servicio.usuariosConPlanActivo()).thenReturn(List.of(1, 2, 3));
        when(servicio.verificar(1)).thenReturn(new ReplanificacionAutomaticaService.Resultado(true, "ok"));
        when(servicio.verificar(2)).thenThrow(new IllegalStateException("fallo inesperado"));
        when(servicio.verificar(3)).thenReturn(ReplanificacionAutomaticaService.Resultado.NADA);
        Logger logger = (Logger) LoggerFactory.getLogger(ReplanificacionScheduler.class);
        ListAppender<ILoggingEvent> registro = new ListAppender<>();
        registro.start();
        logger.addAppender(registro);

        try {
            new ReplanificacionScheduler(servicio).verificarATodos();
        } finally {
            logger.detachAppender(registro);
        }

        List<String> infos = registro.list.stream().filter(e -> e.getLevel() == Level.INFO).map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(infos).hasSize(1);
        assertThat(infos.get(0)).startsWith("Replanificacion automatica:")
            .contains("3 usuarios").contains("1 replanificados").contains("1 con error").contains(" ms");
    }
}
