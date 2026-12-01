package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// Convierte los bloques de disponibilidad (semana tipo + excepciones) en
// huecos libres con fecha y hora reales.
//
// Para cada dia:
//   libre = (bloques que agregan tiempo) menos (bloques que bloquean tiempo)
// Los bloques recurrentes aplican a todos los dias de esa semana; las
// excepciones, solo a su fecha. Todo lo anterior a "desde" se descarta.
public final class ProyectorDisponibilidad {

    private ProyectorDisponibilidad() {
    }

    public static List<Intervalo> intervalosLibres(List<BloqueEntrada> bloques, LocalDateTime desde, LocalDate hasta) {
        List<Intervalo> resultado = new ArrayList<>();
        for (LocalDate dia = desde.toLocalDate(); !dia.isAfter(hasta); dia = dia.plusDays(1)) {
            List<Intervalo> agregan = new ArrayList<>();
            List<Intervalo> bloquean = new ArrayList<>();
            for (BloqueEntrada bloque : bloques) {
                if (!aplicaAlDia(bloque, dia)) {
                    continue;
                }
                Intervalo tramo = new Intervalo(dia.atTime(bloque.horaInicio()), dia.atTime(bloque.horaFin()));
                (bloque.esDisponible() ? agregan : bloquean).add(tramo);
            }
            for (Intervalo libre : restar(unir(agregan), unir(bloquean))) {
                Intervalo recortado = recortarDesde(libre, desde);
                if (recortado != null) {
                    resultado.add(recortado);
                }
            }
        }
        return resultado;
    }

    private static boolean aplicaAlDia(BloqueEntrada bloque, LocalDate dia) {
        if (bloque.recurrente()) {
            return bloque.diaSemana() == dia.getDayOfWeek().getValue();
        }
        return dia.equals(bloque.fecha());
    }

    // Junta los tramos que se superponen o se tocan en uno solo.
    static List<Intervalo> unir(List<Intervalo> tramos) {
        List<Intervalo> ordenados = new ArrayList<>(tramos);
        ordenados.sort(Comparator.comparing(Intervalo::inicio));
        List<Intervalo> unidos = new ArrayList<>();
        for (Intervalo tramo : ordenados) {
            if (!unidos.isEmpty() && !tramo.inicio().isAfter(ultimo(unidos).fin())) {
                Intervalo anterior = unidos.remove(unidos.size() - 1);
                LocalDateTime fin = tramo.fin().isAfter(anterior.fin()) ? tramo.fin() : anterior.fin();
                unidos.add(new Intervalo(anterior.inicio(), fin));
            } else {
                unidos.add(tramo);
            }
        }
        return unidos;
    }

    // Quita de los tramos libres las partes que caen dentro de los bloqueados.
    static List<Intervalo> restar(List<Intervalo> libres, List<Intervalo> bloqueados) {
        List<Intervalo> resultado = libres;
        for (Intervalo bloqueado : bloqueados) {
            List<Intervalo> nuevo = new ArrayList<>();
            for (Intervalo libre : resultado) {
                if (!libre.seSuperpone(bloqueado)) {
                    nuevo.add(libre);
                    continue;
                }
                if (libre.inicio().isBefore(bloqueado.inicio())) {
                    nuevo.add(new Intervalo(libre.inicio(), bloqueado.inicio()));
                }
                if (bloqueado.fin().isBefore(libre.fin())) {
                    nuevo.add(new Intervalo(bloqueado.fin(), libre.fin()));
                }
            }
            resultado = nuevo;
        }
        return resultado;
    }

    // Devuelve null si el tramo ya paso por completo.
    private static Intervalo recortarDesde(Intervalo tramo, LocalDateTime desde) {
        if (!tramo.fin().isAfter(desde)) {
            return null;
        }
        LocalDateTime inicio = tramo.inicio().isBefore(desde) ? desde : tramo.inicio();
        return new Intervalo(inicio, tramo.fin());
    }

    private static Intervalo ultimo(List<Intervalo> lista) {
        return lista.get(lista.size() - 1);
    }
}
