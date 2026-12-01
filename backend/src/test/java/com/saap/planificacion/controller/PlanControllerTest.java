package com.saap.planificacion.controller;

import com.saap.planificacion.dto.VerificacionDesvioResponse;
import com.saap.planificacion.dto.ProgresoResponse;
import com.saap.planificacion.progreso.ProgresoService;
import com.saap.planificacion.service.PlanService;
import com.saap.planificacion.service.ReplanificacionAutomaticaService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlanControllerTest {

    private final PlanService planService = mock(PlanService.class);
    private final ReplanificacionAutomaticaService automatica = mock(ReplanificacionAutomaticaService.class);
    private final ProgresoService progresoService = mock(ProgresoService.class);
    private final PlanController controlador = new PlanController(planService, automatica, progresoService);

    @Test
    void verificarDesvioSoloActuaSobreElUsuarioAutenticado() {
        when(automatica.verificar(7)).thenReturn(new ReplanificacionAutomaticaService.Resultado(true, "Se agregaron 2 y se quitaron 1"));

        VerificacionDesvioResponse respuesta = controlador.verificarDesvio(7);

        assertThat(respuesta.replanificado()).isTrue();
        assertThat(respuesta.resumen()).contains("agregaron 2");
        verify(automatica).verificar(7);
        verify(automatica, never()).verificar(8);
    }

    @Test
    void elProgresoSeCalculaParaElUsuarioAutenticado() {
        ProgresoResponse esperado = mock(ProgresoResponse.class);
        when(progresoService.obtener(7, 3)).thenReturn(esperado);

        assertThat(controlador.progreso(7, 3)).isSameAs(esperado);
        verify(progresoService).obtener(7, 3);
        verify(progresoService, never()).obtener(eq(8), anyInt());
    }
}
