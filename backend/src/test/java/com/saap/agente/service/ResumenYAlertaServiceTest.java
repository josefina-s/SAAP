package com.saap.agente.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.agente.dto.AlertaResponse;
import com.saap.agente.dto.ResumenResponse;
import com.saap.agente.excepcion.AlertaNoEncontradaException;
import com.saap.agente.ia.FakeAgenteIA;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests de CU-10 (resumen academico) y del lado del estudiante de CU-06 (alertas).
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ResumenYAlertaServiceTest {

    private static final Integer USUARIO = 1;

    @Mock
    private DashboardService dashboardService;
    @Mock
    private AlertaRepository alertaRepository;

    private final FakeAgenteIA agente = new FakeAgenteIA();
    private final ObjectMapper json = new ObjectMapper();

    // ---- helpers ----------------------------------------------------------

    private DashboardResponse dashboard(int sesiones, int actividades, int notas) {
        DashboardResponse.Horas horas = new DashboardResponse.Horas(
            sesiones * 60, sesiones, sesiones, sesiones == 0 ? null : new BigDecimal("4.0"),
            sesiones == 0 ? List.of() : List.of(new DashboardResponse.MinutosPorMateria(1, "Algebra", sesiones * 60, sesiones)),
            List.of(), List.of(), List.of());
        DashboardResponse.Cumplimiento cumplimiento = new DashboardResponse.Cumplimiento(
            actividades, 0, 0, 0, actividades == 0 ? null : 100, actividades * 120, actividades * 120, sesiones * 60, List.of());
        DashboardResponse.Notas notasResumen = new DashboardResponse.Notas(
            notas, notas == 0 ? null : new BigDecimal("8.00"), null, 0, 0, List.of(), List.of());
        List<DashboardResponse.ProgresoMateria> progreso = List.of(new DashboardResponse.ProgresoMateria(1, "Algebra", 60,
            List.of(new DashboardResponse.ProgresoUnidad(11, "Matrices", 60))));
        return new DashboardResponse(LocalDate.of(2026, 9, 27), LocalDate.of(2026, 10, 26), null, horas, progreso, cumplimiento, notasResumen);
    }

    private ResumenService resumenService(DashboardResponse dashboard) {
        when(dashboardService.obtener(USUARIO, null, null, null)).thenReturn(dashboard);
        return new ResumenService(dashboardService, alertaRepository, agente, json);
    }

    private Alerta alerta(int id, int usuario) {
        Alerta alerta = new Alerta(usuario, 7, LocalDateTime.of(2026, 10, 26, 12, 0), "Mensaje", "Sugerencia", true, "K:1");
        org.springframework.test.util.ReflectionTestUtils.setField(alerta, "id", id);
        return alerta;
    }

    // ---- CU-10: resumen -----------------------------------------------------------------

    @Test
    void elResumenSeGeneraConLaIAYTraeLasMetricas() {
        DashboardResponse metricas = dashboard(5, 3, 2);

        ResumenResponse resumen = resumenService(metricas).generar(USUARIO, null, null);

        assertThat(resumen.resumen()).isEqualTo("Resumen redactado por la IA");
        assertThat(resumen.generadoConIA()).isTrue();
        assertThat(resumen.datosInsuficientes()).isFalse();
        assertThat(resumen.mensaje()).isNull();
        assertThat(resumen.dashboard()).isSameAs(metricas);
    }

    @Test
    void laIARecibeLasCifrasDelDashboardYNoLosIds() throws Exception {
        resumenService(dashboard(5, 3, 2)).generar(USUARIO, null, null);

        JsonNode datos = json.readTree(agente.datosDeResumen.get(0));
        assertThat(datos.path("horas").path("minutosTotales").asInt()).isEqualTo(300);
        assertThat(datos.path("horas").path("porMateria").path(0).path("materia").asText()).isEqualTo("Algebra");
        assertThat(datos.path("cumplimiento").path("porcentaje").asInt()).isEqualTo(100);
        assertThat(datos.path("progreso").path(0).path("promedio").asInt()).isEqualTo(60);
        assertThat(datos.path("notas").path("promedio").asDouble()).isEqualTo(8.0);
        assertThat(datos.path("periodo").path("desde").asText()).isEqualTo("2026-09-27");
        assertThat(agente.datosDeResumen.get(0)).doesNotContain("materiaId").doesNotContain("unidadId");
    }

    @Test
    void sinActividadSuficienteSeAvisaYNoSeLlamaALaIA() {
        // E1: no hay sesiones, ni actividades del plan, ni notas
        ResumenResponse resumen = resumenService(dashboard(0, 0, 0)).generar(USUARIO, null, null);

        assertThat(resumen.resumen()).isNull();
        assertThat(resumen.datosInsuficientes()).isTrue();
        assertThat(resumen.mensaje()).contains("actividad suficiente").contains("cronómetro");
        assertThat(agente.datosDeResumen).isEmpty();
    }

    @Test
    void conSoloUnaNotaYaHayAlgoParaResumir() {
        assertThat(resumenService(dashboard(0, 0, 1)).generar(USUARIO, null, null).datosInsuficientes()).isFalse();
    }

    @Test
    void siLaIAFallaSeInformaYSeOfreceElDashboard() {
        // E2
        agente.caido = true;
        DashboardResponse metricas = dashboard(5, 3, 2);

        ResumenResponse resumen = resumenService(metricas).generar(USUARIO, null, null);

        assertThat(resumen.resumen()).isNull();
        assertThat(resumen.generadoConIA()).isFalse();
        assertThat(resumen.datosInsuficientes()).isFalse();
        assertThat(resumen.mensaje()).contains("No pude generar el resumen").contains("métricas");
        assertThat(resumen.dashboard()).isSameAs(metricas); // las metricas siguen disponibles
    }

    @Test
    void elPeriodoPedidoSePasaAlDashboard() {
        LocalDate desde = LocalDate.of(2026, 10, 1);
        LocalDate hasta = LocalDate.of(2026, 10, 15);
        when(dashboardService.obtener(USUARIO, desde, hasta, null)).thenReturn(dashboard(2, 1, 0));

        new ResumenService(dashboardService, alertaRepository, agente, json).generar(USUARIO, desde, hasta);

        verify(dashboardService).obtener(USUARIO, desde, hasta, null);
    }

    // ---- CU-06: alertas del estudiante -------------------------------------------------------

    @Test
    void elEstudianteVeSusAlertasEnHoraLocal() {
        when(alertaRepository.findByUsuarioIdOrderByFechaDescIdDesc(USUARIO)).thenReturn(List.of(alerta(5, USUARIO)));
        AlertaService servicio = new AlertaService(alertaRepository, mock(SeguimientoService.class));

        List<AlertaResponse> alertas = servicio.listar(USUARIO);

        assertThat(alertas).hasSize(1);
        assertThat(alertas.get(0).mensaje()).isEqualTo("Mensaje");
        assertThat(alertas.get(0).fecha()).isEqualTo(LocalDateTime.of(2026, 10, 26, 9, 0)); // 12:00 UTC = 09:00 en Buenos Aires
        assertThat(alertas.get(0).leida()).isFalse();
    }

    @Test
    void marcarUnaAlertaComoLeida() {
        Alerta alerta = alerta(5, USUARIO);
        when(alertaRepository.findByIdAndUsuarioId(5, USUARIO)).thenReturn(Optional.of(alerta));

        AlertaResponse respuesta = new AlertaService(alertaRepository, mock(SeguimientoService.class)).marcarLeida(USUARIO, 5);

        assertThat(respuesta.leida()).isTrue();
        assertThat(alerta.isLeida()).isTrue();
    }

    @Test
    void noSePuedeMarcarLaAlertaDeOtroUsuario() {
        when(alertaRepository.findByIdAndUsuarioId(5, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> new AlertaService(alertaRepository, mock(SeguimientoService.class)).marcarLeida(2, 5))
            .isInstanceOf(AlertaNoEncontradaException.class);
    }

    @Test
    void laEvaluacionBajoDemandaDevuelveLasAlertasNuevas() {
        SeguimientoService seguimiento = mock(SeguimientoService.class);
        when(seguimiento.evaluar(USUARIO)).thenReturn(List.of(alerta(9, USUARIO)));

        List<AlertaResponse> nuevas = new AlertaService(alertaRepository, seguimiento).evaluarAhora(USUARIO);

        assertThat(nuevas).extracting(AlertaResponse::id).containsExactly(9);
        verify(seguimiento).evaluar(USUARIO);
    }
}
