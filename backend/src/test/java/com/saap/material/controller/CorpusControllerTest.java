package com.saap.material.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.saap.material.dto.CorpusResponse;
import com.saap.material.service.CorpusService;
import org.junit.jupiter.api.Test;

class CorpusControllerTest {

    private final CorpusService servicio = mock(CorpusService.class);
    private final CorpusController controlador = new CorpusController(servicio);

    @Test
    void elResumenSeCalculaParaElUsuarioAutenticado() {
        when(servicio.resumen(7)).thenReturn(new CorpusResponse(3, 41));

        CorpusResponse resumen = controlador.resumen(7);

        assertThat(resumen.materiales()).isEqualTo(3);
        assertThat(resumen.fragmentos()).isEqualTo(41);
        verify(servicio).resumen(7);
    }
}
