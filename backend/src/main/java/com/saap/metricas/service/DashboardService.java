package com.saap.metricas.service;

import com.saap.academico.excepcion.MateriaNoEncontradaException;
import com.saap.academico.model.EstadoMateria;
import com.saap.academico.model.Evaluacion;
import com.saap.academico.model.Materia;
import com.saap.academico.model.Unidad;
import com.saap.academico.repository.MateriaRepository;
import com.saap.common.util.ZonaHoraria;
import com.saap.estudio.model.EstadoSesion;
import com.saap.estudio.model.SesionEstudio;
import com.saap.estudio.repository.SesionEstudioRepository;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.metricas.dto.DashboardResponse.Cumplimiento;
import com.saap.metricas.dto.DashboardResponse.Horas;
import com.saap.metricas.dto.DashboardResponse.MinutosPorMateria;
import com.saap.metricas.dto.DashboardResponse.NotaEvaluacion;
import com.saap.metricas.dto.DashboardResponse.Notas;
import com.saap.metricas.dto.DashboardResponse.ProgresoMateria;
import com.saap.metricas.dto.DashboardResponse.ProgresoUnidad;
import com.saap.metricas.dto.DashboardResponse.PromedioMateria;
import com.saap.metricas.dto.DashboardResponse.Punto;
import com.saap.metricas.dto.DashboardResponse.PuntoCumplimiento;
import com.saap.metricas.excepcion.PeriodoInvalidoException;
import com.saap.planificacion.model.ActividadPlanificada;
import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.model.EstadoPlan;
import com.saap.planificacion.repository.ActividadPlanificadaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// CU-09: dashboard de cumplimiento y metricas. Es de solo lectura: cada vez
// que se pide, se calcula con consultas sobre las sesiones de estudio, las
// actividades del plan, las unidades y las evaluaciones. No guarda nada.
//
// Los dias se cuentan en hora de Buenos Aires; la base guarda UTC, asi que
// el periodo se convierte a UTC para consultar y cada dato se vuelve a
// pasar a hora local para ubicarlo en su dia.
@Service
@Transactional(readOnly = true)
public class DashboardService {

    // Con mas de un anio el grafico diario ya no se puede leer.
    private static final int DIAS_MAXIMOS = 366;
    private static final int DIAS_POR_DEFECTO = 30;

    private final MateriaRepository materiaRepository;
    private final SesionEstudioRepository sesionRepository;
    private final ActividadPlanificadaRepository actividadRepository;
    private final Clock reloj;

    public DashboardService(
        MateriaRepository materiaRepository,
        SesionEstudioRepository sesionRepository,
        ActividadPlanificadaRepository actividadRepository,
        Clock reloj
    ) {
        this.materiaRepository = materiaRepository;
        this.sesionRepository = sesionRepository;
        this.actividadRepository = actividadRepository;
        this.reloj = reloj;
    }

    // desde y hasta son opcionales: por defecto, los ultimos 30 dias hasta hoy.
    // materiaId es opcional: filtra todo el dashboard a una materia.
    public DashboardResponse obtener(Integer usuarioId, LocalDate desde, LocalDate hasta, Integer materiaId) {
        LocalDateTime ahora = ZonaHoraria.ahoraLocal(reloj);
        LocalDate fin = hasta != null ? hasta : ahora.toLocalDate();
        LocalDate inicio = desde != null ? desde : fin.minusDays(DIAS_POR_DEFECTO - 1);
        validarPeriodo(inicio, fin);

        List<Materia> todas = materiaRepository.findByUsuarioId(usuarioId);
        List<Materia> materias = todas;
        if (materiaId != null) {
            materias = List.of(todas.stream()
                .filter(m -> m.getId().equals(materiaId))
                .findFirst()
                .orElseThrow(() -> new MateriaNoEncontradaException(materiaId)));
        }
        Map<Integer, Materia> materiaPorId = new HashMap<>();
        materias.forEach(m -> materiaPorId.put(m.getId(), m));

        // Se consulta [inicio, fin + 1 dia) en UTC: el periodo es en dias de Buenos Aires.
        LocalDateTime desdeUtc = ZonaHoraria.aUtc(inicio.atStartOfDay());
        LocalDateTime hastaUtc = ZonaHoraria.aUtc(fin.plusDays(1).atStartOfDay());

        List<SesionEstudio> sesiones = materias.isEmpty() ? List.of()
            : sesionRepository.findByMateriaIdInAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(
                materiaPorId.keySet(), desdeUtc, hastaUtc).stream()
                .filter(s -> s.getEstado() != EstadoSesion.EN_CURSO && s.getDuracionMinutos() != null)
                .toList();
        List<ActividadPlanificada> actividades = actividadRepository
            .findByPlanUsuarioIdAndFechaInicioGreaterThanEqualAndFechaInicioLessThan(usuarioId, desdeUtc, hastaUtc).stream()
            .filter(a -> materiaPorId.containsKey(a.getMateriaId()))
            .toList();

        Horas horas = calcularHoras(sesiones, materiaPorId, inicio, fin);
        return new DashboardResponse(
            inicio, fin, materiaId,
            horas,
            calcularProgreso(materias, materiaId != null),
            calcularCumplimiento(actividades, horas, inicio, fin, ahora),
            calcularNotas(materias, inicio, fin)
        );
    }

    private void validarPeriodo(LocalDate inicio, LocalDate fin) {
        if (inicio.isAfter(fin)) {
            throw new PeriodoInvalidoException("La fecha desde no puede ser posterior a la fecha hasta");
        }
        if (ChronoUnit.DAYS.between(inicio, fin) + 1 > DIAS_MAXIMOS) {
            throw new PeriodoInvalidoException("El periodo no puede superar los " + DIAS_MAXIMOS + " dias");
        }
    }

    // ---- Horas estudiadas -------------------------------------------------

    private Horas calcularHoras(List<SesionEstudio> sesiones, Map<Integer, Materia> materiaPorId, LocalDate inicio, LocalDate fin) {
        Map<LocalDate, Integer> minutosPorDia = new HashMap<>();
        Map<Integer, int[]> porMateria = new LinkedHashMap<>(); // [minutos, sesiones]
        int total = 0;
        int sumaValoraciones = 0;
        int valoradas = 0;

        for (SesionEstudio sesion : sesiones) {
            int minutos = sesion.getDuracionMinutos();
            LocalDate dia = ZonaHoraria.aLocal(sesion.getFechaInicio()).toLocalDate();
            minutosPorDia.merge(dia, minutos, Integer::sum);
            int[] acumulado = porMateria.computeIfAbsent(sesion.getMateriaId(), id -> new int[2]);
            acumulado[0] += minutos;
            acumulado[1]++;
            total += minutos;
            if (sesion.getValoracion() != null) {
                sumaValoraciones += sesion.getValoracion();
                valoradas++;
            }
        }

        List<MinutosPorMateria> listaMaterias = new ArrayList<>();
        porMateria.forEach((id, datos) ->
            listaMaterias.add(new MinutosPorMateria(id, materiaPorId.get(id).getNombre(), datos[0], datos[1])));
        listaMaterias.sort(Comparator.comparingInt(MinutosPorMateria::minutos).reversed());

        BigDecimal valoracionPromedio = valoradas == 0 ? null
            : BigDecimal.valueOf(sumaValoraciones).divide(BigDecimal.valueOf(valoradas), 1, RoundingMode.HALF_UP);

        return new Horas(
            total, sesiones.size(), minutosPorDia.size(), valoracionPromedio, listaMaterias,
            serieDiaria(minutosPorDia, inicio, fin),
            serieSemanal(minutosPorDia, inicio, fin),
            serieMensual(minutosPorDia, inicio, fin)
        );
    }

    // Un punto por cada dia del periodo, con 0 en los dias sin estudio.
    private List<Punto> serieDiaria(Map<LocalDate, Integer> minutosPorDia, LocalDate inicio, LocalDate fin) {
        List<Punto> puntos = new ArrayList<>();
        for (LocalDate dia = inicio; !dia.isAfter(fin); dia = dia.plusDays(1)) {
            puntos.add(new Punto(dia, minutosPorDia.getOrDefault(dia, 0)));
        }
        return puntos;
    }

    // Un punto por semana (de lunes a domingo), identificada por su lunes.
    // La primera y la ultima semana pueden ser parciales; solo suman los
    // dias del periodo.
    private List<Punto> serieSemanal(Map<LocalDate, Integer> minutosPorDia, LocalDate inicio, LocalDate fin) {
        Map<LocalDate, Integer> porSemana = new LinkedHashMap<>();
        for (LocalDate lunes = lunesDe(inicio); !lunes.isAfter(lunesDe(fin)); lunes = lunes.plusWeeks(1)) {
            porSemana.put(lunes, 0);
        }
        minutosPorDia.forEach((dia, minutos) -> porSemana.merge(lunesDe(dia), minutos, Integer::sum));
        return porSemana.entrySet().stream().map(e -> new Punto(e.getKey(), e.getValue())).toList();
    }

    // Un punto por mes, identificado por su primer dia.
    private List<Punto> serieMensual(Map<LocalDate, Integer> minutosPorDia, LocalDate inicio, LocalDate fin) {
        Map<YearMonth, Integer> porMes = new LinkedHashMap<>();
        for (YearMonth mes = YearMonth.from(inicio); !mes.isAfter(YearMonth.from(fin)); mes = mes.plusMonths(1)) {
            porMes.put(mes, 0);
        }
        minutosPorDia.forEach((dia, minutos) -> porMes.merge(YearMonth.from(dia), minutos, Integer::sum));
        return porMes.entrySet().stream().map(e -> new Punto(e.getKey().atDay(1), e.getValue())).toList();
    }

    private LocalDate lunesDe(LocalDate fecha) {
        return fecha.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    // ---- Progreso por materia ----------------------------------------------

    // Sin filtro: las materias en curso (las archivadas y las cerradas ya no
    // tienen nada por avanzar). Con filtro: la materia pedida, sea cual sea su estado.
    private List<ProgresoMateria> calcularProgreso(List<Materia> materias, boolean filtradoPorMateria) {
        List<ProgresoMateria> resultado = new ArrayList<>();
        for (Materia materia : materias) {
            if (!filtradoPorMateria && (materia.isArchivada() || materia.getEstado() != EstadoMateria.CURSANDO)) {
                continue;
            }
            List<ProgresoUnidad> unidades = materia.getUnidades().stream()
                .sorted(Comparator.comparing(Unidad::getOrden))
                .map(u -> new ProgresoUnidad(u.getId(), u.getNombre(), u.getProgreso()))
                .toList();
            Integer promedio = unidades.isEmpty() ? null
                : (int) Math.round(unidades.stream().mapToInt(ProgresoUnidad::progreso).average().orElse(0));
            resultado.add(new ProgresoMateria(materia.getId(), materia.getNombre(), promedio, unidades));
        }
        resultado.sort(Comparator.comparing(ProgresoMateria::materiaNombre));
        return resultado;
    }

    // ---- Cumplimiento del plan ---------------------------------------------

    private Cumplimiento calcularCumplimiento(
        List<ActividadPlanificada> actividades, Horas horas, LocalDate inicio, LocalDate fin, LocalDateTime ahora
    ) {
        int cumplidas = 0;
        int noCumplidas = 0;
        int pendientes = 0;
        int reprogramadas = 0;
        int minutosPlanificados = 0;
        int minutosCumplidos = 0;
        Map<LocalDate, Integer> planificadoPorDia = new HashMap<>();

        for (ActividadPlanificada actividad : actividades) {
            // Lo pendiente de un plan que ya fue reemplazado quedo obsoleto: no cuenta.
            boolean planVigente = actividad.getPlan().getEstado() == EstadoPlan.ACTIVO;
            if (actividad.getEstado() == EstadoActividad.PENDIENTE && !planVigente) {
                continue;
            }
            if (actividad.getEstado() == EstadoActividad.REPROGRAMADA) {
                reprogramadas++;
                continue;
            }

            LocalDateTime fechaFin = ZonaHoraria.aLocal(actividad.getFechaFin());
            boolean vencida = !fechaFin.isAfter(ahora);
            int minutos = (int) Duration.between(actividad.getFechaInicio(), actividad.getFechaFin()).toMinutes();

            boolean cuentaComoPlanificada;
            switch (actividad.getEstado()) {
                case CUMPLIDA -> {
                    cumplidas++;
                    minutosCumplidos += minutos;
                    cuentaComoPlanificada = true;
                }
                case NO_CUMPLIDA -> {
                    noCumplidas++;
                    cuentaComoPlanificada = true;
                }
                default -> { // PENDIENTE de un plan vigente
                    if (vencida) {
                        noCumplidas++; // paso su horario y no se estudio
                    } else {
                        pendientes++;
                    }
                    cuentaComoPlanificada = vencida;
                }
            }
            if (cuentaComoPlanificada) {
                minutosPlanificados += minutos;
                planificadoPorDia.merge(ZonaHoraria.aLocal(actividad.getFechaInicio()).toLocalDate(), minutos, Integer::sum);
            }
        }

        Integer porcentaje = (cumplidas + noCumplidas) == 0 ? null
            : (int) Math.round(100.0 * cumplidas / (cumplidas + noCumplidas));

        // Planificado contra estudiado, semana por semana.
        Map<LocalDate, Integer> planificadoPorSemana = new HashMap<>();
        planificadoPorDia.forEach((dia, minutos) -> planificadoPorSemana.merge(lunesDe(dia), minutos, Integer::sum));
        List<PuntoCumplimiento> porSemana = horas.porSemana().stream()
            .map(punto -> new PuntoCumplimiento(punto.fecha(), planificadoPorSemana.getOrDefault(punto.fecha(), 0), punto.minutos()))
            .toList();

        return new Cumplimiento(
            cumplidas, noCumplidas, pendientes, reprogramadas, porcentaje,
            minutosPlanificados, minutosCumplidos, horas.minutosTotales(), porSemana
        );
    }

    // ---- Notas ----------------------------------------------------------------

    private Notas calcularNotas(List<Materia> materias, LocalDate inicio, LocalDate fin) {
        List<NotaEvaluacion> evolucion = new ArrayList<>();
        Map<Integer, List<BigDecimal>> notasPorMateria = new LinkedHashMap<>();

        for (Materia materia : materias) {
            for (Evaluacion evaluacion : materia.getEvaluaciones()) {
                boolean enPeriodo = !evaluacion.getFecha().isBefore(inicio) && !evaluacion.getFecha().isAfter(fin);
                if (evaluacion.getNota() == null || !enPeriodo) {
                    continue;
                }
                evolucion.add(new NotaEvaluacion(
                    evaluacion.getFecha(), evaluacion.getTitulo(), evaluacion.getTipo().name(),
                    materia.getId(), materia.getNombre(), evaluacion.getNota()
                ));
                notasPorMateria.computeIfAbsent(materia.getId(), id -> new ArrayList<>()).add(evaluacion.getNota());
            }
        }
        evolucion.sort(Comparator.comparing(NotaEvaluacion::fecha));

        Map<Integer, Materia> porId = new HashMap<>();
        materias.forEach(m -> porId.put(m.getId(), m));
        List<PromedioMateria> promedios = new ArrayList<>();
        notasPorMateria.forEach((id, notas) ->
            promedios.add(new PromedioMateria(id, porId.get(id).getNombre(), promedio(notas), notas.size())));
        promedios.sort(Comparator.comparing(PromedioMateria::materiaNombre));

        // Las notas finales no tienen fecha: se toman todas las materias cerradas.
        List<BigDecimal> finales = new ArrayList<>();
        int aprobadas = 0;
        int desaprobadas = 0;
        for (Materia materia : materias) {
            if (materia.getNotaFinal() != null) {
                finales.add(materia.getNotaFinal());
            }
            if (materia.getEstado() == EstadoMateria.APROBADA) {
                aprobadas++;
            } else if (materia.getEstado() == EstadoMateria.DESAPROBADA) {
                desaprobadas++;
            }
        }

        List<BigDecimal> todasLasNotas = evolucion.stream().map(NotaEvaluacion::nota).toList();
        return new Notas(
            evolucion.size(),
            todasLasNotas.isEmpty() ? null : promedio(todasLasNotas),
            finales.isEmpty() ? null : promedio(finales),
            aprobadas, desaprobadas, evolucion, promedios
        );
    }

    private BigDecimal promedio(List<BigDecimal> valores) {
        BigDecimal suma = valores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return suma.divide(BigDecimal.valueOf(valores.size()), 2, RoundingMode.HALF_UP);
    }
}
