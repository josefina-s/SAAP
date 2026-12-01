package com.saap.material.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.saap.material.dto.CorpusResponse;
import com.saap.material.model.EstadoIndexado;
import com.saap.material.model.Material;
import com.saap.material.model.TipoMaterial;
import com.saap.material.rag.AlmacenVectorial;
import com.saap.material.rag.CorpusNoDisponibleException;
import com.saap.material.repository.MaterialRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CorpusServiceTest {

    private static final Integer USUARIO = 7;

    private final MaterialRepository materialRepository = mock(MaterialRepository.class);
    private final AlmacenVectorial almacen = mock(AlmacenVectorial.class);
    private final CorpusService servicio = new CorpusService(materialRepository, almacen);

    private Material material(EstadoIndexado estado) {
        Material m = new Material(USUARIO, 5, null, TipoMaterial.ARCHIVO, "x", LocalDateTime.of(2026, 11, 1, 12, 0), new ArrayList<>());
        m.marcarIndexado(estado, null, null);
        return m;
    }

    @Test
    void cuentaLosMaterialesEnElCorpusYLosFragmentosDelUsuario() {
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of(
            material(EstadoIndexado.EN_CORPUS), material(EstadoIndexado.EN_CORPUS), material(EstadoIndexado.SIN_INDEXAR),
            material(EstadoIndexado.ERROR), material(EstadoIndexado.INDEXANDO)));
        when(almacen.contarDeUsuario(USUARIO)).thenReturn(18L);

        assertThat(servicio.resumen(USUARIO)).isEqualTo(new CorpusResponse(2, 18));
    }

    @Test
    void sinMaterialEsUnCorpusVacio() {
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of());

        assertThat(servicio.resumen(USUARIO)).isEqualTo(new CorpusResponse(0, 0));
    }

    @Test
    void siQdrantNoRespondeLaFallaLlegaAlLlamador() {
        when(materialRepository.findByUsuarioIdOrderByFechaCargaDesc(USUARIO)).thenReturn(List.of());
        when(almacen.contarDeUsuario(USUARIO)).thenThrow(new CorpusNoDisponibleException("caido"));

        assertThatThrownBy(() -> servicio.resumen(USUARIO)).isInstanceOf(CorpusNoDisponibleException.class);
    }
}
