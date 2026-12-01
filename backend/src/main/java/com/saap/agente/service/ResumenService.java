package com.saap.agente.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.agente.dto.ResumenResponse;
import com.saap.agente.ia.AgenteIA;
import com.saap.agente.ia.AgenteNoDisponibleException;
import com.saap.agente.model.Alerta;
import com.saap.agente.repository.AlertaRepository;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.service.DashboardService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

// CU-10: resumen academico personalizado. Reutiliza las metricas del dashboard (CU-09)
// y le pide a la IA que las redacte con logros, problemas y recomendaciones.
//   E1 (datos insuficientes): se avisa y se sugiere generar mas actividad, sin llamar a la IA.
//   E2 (la IA falla): se informa y se ofrece el dashboard; la respuesta trae las metricas.
@Service
public class ResumenService {

    private final DashboardService dashboardService;
    private final AlertaRepository alertaRepository;
    private final AgenteIA agente;
    private final ObjectMapper json;

    public ResumenService(DashboardService dashboardService, AlertaRepository alertaRepository, AgenteIA agente, ObjectMapper json) {
        this.dashboardService = dashboardService;
        this.alertaRepository = alertaRepository;
        this.agente = agente;
        this.json = json;
    }

    // desde y hasta son opcionales (por defecto, los ultimos 30 dias).
    // No es transaccional a proposito: la llamada a la IA puede tardar y no debe
    // mantener abierta una conexion con la base de datos.
    public ResumenResponse generar(Integer usuarioId, LocalDate desde, LocalDate hasta) {
        DashboardResponse dashboard = dashboardService.obtener(usuarioId, desde, hasta, null);

        if (datosInsuficientes(dashboard)) {
            return new ResumenResponse(null, false, true,
                "Todavía no hay actividad suficiente para armar un resumen. Estudiá con el cronómetro, marcá las sesiones de tu plan "
                    + "y cargá las notas de tus evaluaciones: con eso el asistente puede decirte cómo venís.",
                dashboard);
        }
        try {
            String resumen = agente.redactarResumen(datosParaLaIA(usuarioId, dashboard));
            return new ResumenResponse(resumen, true, false, null, dashboard);
        } catch (AgenteNoDisponibleException ex) {
            return new ResumenResponse(null, false, false,
                "No pude generar el resumen con el asistente de IA en este momento. Mientras tanto, acá tenés tus métricas.",
                dashboard);
        }
    }

    // Sin sesiones, sin actividades del plan y sin notas no hay nada que resumir.
    private boolean datosInsuficientes(DashboardResponse dashboard) {
        DashboardResponse.Cumplimiento c = dashboard.cumplimiento();
        boolean sinPlan = c.cumplidas() + c.noCumplidas() + c.pendientes() + c.reprogramadas() == 0;
        return dashboard.horas().sesiones() == 0 && sinPlan && dashboard.notas().evaluacionesConNota() == 0;
    }

    // Solo las cifras que necesita la IA, sin ids ni datos personales.
    private String datosParaLaIA(Integer usuarioId, DashboardResponse d) {
        Map<String, Object> datos = new LinkedHashMap<>();
        datos.put("periodo", Map.of("desde", d.desde().toString(), "hasta", d.hasta().toString()));

        Map<String, Object> horas = new LinkedHashMap<>();
        horas.put("minutosTotales", d.horas().minutosTotales());
        horas.put("sesiones", d.horas().sesiones());
        horas.put("diasConEstudio", d.horas().diasConEstudio());
        horas.put("valoracionPromedio", d.horas().valoracionPromedio());
        horas.put("porMateria", d.horas().porMateria().stream()
            .map(m -> Map.of("materia", m.materiaNombre(), "minutos", m.minutos())).toList());
        datos.put("horas", horas);

        Map<String, Object> cumplimiento = new LinkedHashMap<>();
        cumplimiento.put("porcentaje", d.cumplimiento().porcentaje());
        cumplimiento.put("cumplidas", d.cumplimiento().cumplidas());
        cumplimiento.put("noCumplidas", d.cumplimiento().noCumplidas());
        cumplimiento.put("pendientes", d.cumplimiento().pendientes());
        cumplimiento.put("minutosPlanificados", d.cumplimiento().minutosPlanificados());
        datos.put("cumplimiento", cumplimiento);

        datos.put("progreso", d.progreso().stream()
            .map(p -> {
                Map<String, Object> materia = new LinkedHashMap<>();
                materia.put("materia", p.materiaNombre());
                materia.put("promedio", p.progresoPromedio());
                return materia;
            }).toList());

        Map<String, Object> notas = new LinkedHashMap<>();
        notas.put("cantidad", d.notas().evaluacionesConNota());
        notas.put("promedio", d.notas().promedioEvaluaciones());
        notas.put("promedioFinales", d.notas().promedioFinales());
        datos.put("notas", notas);

        datos.put("alertasNoLeidas", alertaRepository.findByUsuarioIdOrderByFechaDescIdDesc(usuarioId).stream()
            .filter(a -> !a.isLeida()).map(Alerta::getMensaje).limit(5).toList());
        try {
            return json.writeValueAsString(datos);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudieron armar los datos del resumen", ex);
        }
    }
}
