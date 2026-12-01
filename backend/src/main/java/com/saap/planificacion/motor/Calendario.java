package com.saap.planificacion.motor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// Funciones de calendario y de sesiones que usan los dos planificadores.
final class Calendario {

    private Calendario() {
    }

    // Huecos libres agrupados por dia (listas modificables: al ubicar una sesion se recorta el hueco).
    static Map<LocalDate, List<Intervalo>> libresPorDia(EntradaMotor entrada, LocalDateTime desde, LocalDate hasta) {
        Map<LocalDate, List<Intervalo>> porDia = new TreeMap<>();
        // Las sesiones fijas (replanificacion) ocupan su hueco: lo nuevo no se solapa con ellas.
        List<Intervalo> ocupados = entrada.sesionesFijas().stream().map(s -> new Intervalo(s.inicio(), s.fin())).toList();
        List<Intervalo> disponibles = ProyectorDisponibilidad.restar(
                ProyectorDisponibilidad.intervalosLibres(entrada.bloques(), desde, hasta), ocupados);
        for (Intervalo libre : disponibles) {
            porDia.computeIfAbsent(libre.inicio().toLocalDate(), d -> new ArrayList<>()).add(libre);
        }
        return porDia;
    }

    // Minutos de las sesiones fijas que empiezan ese dia (cuentan para los topes diario y semanal).
    static int minutosFijosDelDia(EntradaMotor entrada, LocalDate dia) {
        return entrada.sesionesFijas().stream()
                .filter(s -> s.inicio().toLocalDate().equals(dia))
                .mapToInt(s -> (int) new Intervalo(s.inicio(), s.fin()).minutos()).sum();
    }

    // Lo mismo por semana (la clave es el lunes de la semana).
    static Map<LocalDate, Integer> minutosFijosPorSemana(EntradaMotor entrada) {
        Map<LocalDate, Integer> porSemana = new java.util.HashMap<>();
        for (var sesion : entrada.sesionesFijas()) {
            porSemana.merge(semanaDe(sesion.inicio().toLocalDate()),
                    (int) new Intervalo(sesion.inicio(), sesion.fin()).minutos(), Integer::sum);
        }
        return porSemana;
    }

    // Minutos fijos de una unidad del tipo indicado (para descontarlos del trabajo pendiente).
    static int minutosFijosDeUnidad(EntradaMotor entrada, Integer materiaId, Integer unidadId, TipoActividad tipo) {
        return entrada.sesionesFijas().stream()
                .filter(s -> s.materiaId().equals(materiaId) && unidadId.equals(s.unidadId()) && s.tipo() == tipo)
                .mapToInt(s -> (int) new Intervalo(s.inicio(), s.fin()).minutos()).sum();
    }

    static int minutosLibres(List<Intervalo> huecos) {
        return huecos == null ? 0 : huecos.stream().mapToInt(i -> (int) i.minutos()).sum();
    }

    // El lunes de la semana del dia dado: identifica la semana.
    static LocalDate semanaDe(LocalDate dia) {
        return dia.with(DayOfWeek.MONDAY);
    }

    // Largo de una sesion de estudio: lo que se pide, sin pasar del maximo, del hueco ni de lo
    // que le falta a la unidad; nunca menos del minimo. Si despues de la sesion le quedaria a la
    // unidad menos que el minimo, se achica para que el resto tambien sea una sesion valida.
    // Devuelve 0 si no se puede armar una sesion valida.
    static int largoDeSesion(ConfiguracionMotor config, int faltaUnidad, int pedido, int hueco) {
        int largo = Math.min(Math.min(faltaUnidad, pedido), Math.min(config.sesionMaxMinutos(), hueco));
        if (largo < config.sesionMinMinutos()) {
            return 0;
        }
        int resto = faltaUnidad - largo;
        if (resto > 0 && resto < config.sesionMinMinutos()) {
            largo = faltaUnidad - config.sesionMinMinutos();
            if (largo < config.sesionMinMinutos()) {
                return 0;
            }
        }
        return largo;
    }

    // Corta de los huecos del dia una sesion de "largo" minutos en el primer hueco donde entre y
    // devuelve su inicio (null si no entra en ninguno). El hueco se achica o desaparece.
    static LocalDateTime tomarHueco(List<Intervalo> huecos, int largo) {
        for (int i = 0; i < huecos.size(); i++) {
            Intervalo hueco = huecos.get(i);
            if (hueco.minutos() < largo) {
                continue;
            }
            LocalDateTime fin = hueco.inicio().plusMinutes(largo);
            if (fin.isBefore(hueco.fin())) {
                huecos.set(i, new Intervalo(fin, hueco.fin()));
            } else {
                huecos.remove(i);
            }
            return hueco.inicio();
        }
        return null;
    }
}
