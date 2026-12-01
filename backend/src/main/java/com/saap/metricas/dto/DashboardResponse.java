package com.saap.metricas.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Respuesta del dashboard (CU-09). Todo se calcula al momento con consultas
// sobre las sesiones, el plan, las unidades y las evaluaciones: no se guarda.
// Las fechas son dias de Buenos Aires. Si no hay datos para una seccion, sus
// listas vienen vacias y los contadores en cero: el frontend avisa que faltan
// datos en lugar de dibujar un grafico vacio (CU-09 excepcion E1).
public record DashboardResponse(
    LocalDate desde,
    LocalDate hasta,
    Integer materiaId,
    Horas horas,
    List<ProgresoMateria> progreso,
    Cumplimiento cumplimiento,
    Notas notas
) {

    // Un punto de una serie en el tiempo. "fecha" es el dia, el lunes de la
    // semana o el primer dia del mes, segun la serie.
    public record Punto(LocalDate fecha, int minutos) {
    }

    public record MinutosPorMateria(Integer materiaId, String materiaNombre, int minutos, int sesiones) {
    }

    // Horas estudiadas en el periodo (sesiones finalizadas e interrumpidas).
    public record Horas(
        int minutosTotales,
        int sesiones,
        int diasConEstudio,
        BigDecimal valoracionPromedio,
        List<MinutosPorMateria> porMateria,
        List<Punto> porDia,
        List<Punto> porSemana,
        List<Punto> porMes
    ) {
    }

    public record ProgresoUnidad(Integer unidadId, String nombre, int progreso) {
    }

    // Avance de las unidades de una materia. progresoPromedio es null si la
    // materia no tiene unidades cargadas.
    public record ProgresoMateria(
        Integer materiaId,
        String materiaNombre,
        Integer progresoPromedio,
        List<ProgresoUnidad> unidades
    ) {
    }

    public record PuntoCumplimiento(LocalDate semana, int minutosPlanificados, int minutosEstudiados) {
    }

    // Planificado contra realizado. Solo cuentan las actividades cuyo horario
    // ya paso: lo que todavia no llego se informa aparte como pendiente.
    //   cumplidas / noCumplidas: actividades vencidas (noCumplidas incluye las que
    //                            quedaron pendientes sin estudiar)
    //   pendientes: actividades futuras
    //   reprogramadas: movidas por una replanificacion (no cuentan como planificadas)
    //   porcentaje: cumplidas / (cumplidas + noCumplidas); null si no hay actividades vencidas
    public record Cumplimiento(
        int cumplidas,
        int noCumplidas,
        int pendientes,
        int reprogramadas,
        Integer porcentaje,
        int minutosPlanificados,
        int minutosCumplidos,
        int minutosEstudiados,
        List<PuntoCumplimiento> porSemana
    ) {
    }

    public record NotaEvaluacion(
        LocalDate fecha,
        String titulo,
        String tipo,
        Integer materiaId,
        String materiaNombre,
        BigDecimal nota
    ) {
    }

    public record PromedioMateria(Integer materiaId, String materiaNombre, BigDecimal promedio, int evaluaciones) {
    }

    // Notas de evaluaciones rendidas dentro del periodo (evolucion y promedios)
    // y notas finales de las materias cerradas (sin filtro de fecha).
    public record Notas(
        int evaluacionesConNota,
        BigDecimal promedioEvaluaciones,
        BigDecimal promedioFinales,
        int materiasAprobadas,
        int materiasDesaprobadas,
        List<NotaEvaluacion> evolucion,
        List<PromedioMateria> porMateria
    ) {
    }
}
