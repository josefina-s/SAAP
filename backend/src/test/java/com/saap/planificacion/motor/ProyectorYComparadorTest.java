package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProyectorYComparadorTest {

    private static final LocalDateTime LUNES_08 = LocalDateTime.of(2026, 10, 26, 8, 0);

    // ---- ProyectorDisponibilidad -------------------------------------------

    @Test
    void elBloqueRecurrenteSeProyectaSoloEnSuDiaDeLaSemana() {
        // martes (2) de 18 a 20, mirando de lunes 26 a domingo 1/11
        List<BloqueEntrada> bloques = List.of(new BloqueEntrada(true, 2, null, LocalTime.of(18, 0), LocalTime.of(20, 0), true));

        List<Intervalo> libres = ProyectorDisponibilidad.intervalosLibres(bloques, LUNES_08, LocalDate.of(2026, 11, 1));

        assertEquals(1, libres.size());
        assertEquals(LocalDateTime.of(2026, 10, 27, 18, 0), libres.get(0).inicio());
    }

    @Test
    void unaExcepcionQueBloqueaPartiaElBloqueEnDos() {
        List<BloqueEntrada> bloques = List.of(
                new BloqueEntrada(true, 1, null, LocalTime.of(14, 0), LocalTime.of(20, 0), true),
                new BloqueEntrada(false, null, LocalDate.of(2026, 10, 26), LocalTime.of(16, 0), LocalTime.of(17, 0), false));

        List<Intervalo> libres = ProyectorDisponibilidad.intervalosLibres(bloques, LUNES_08, LocalDate.of(2026, 10, 26));

        assertEquals(2, libres.size());
        assertEquals(LocalDateTime.of(2026, 10, 26, 16, 0), libres.get(0).fin());
        assertEquals(LocalDateTime.of(2026, 10, 26, 17, 0), libres.get(1).inicio());
    }

    @Test
    void loQueYaPasoSeDescartaYElBloqueEnCursoSeRecorta() {
        List<BloqueEntrada> bloques = List.of(
                new BloqueEntrada(true, 1, null, LocalTime.of(6, 0), LocalTime.of(7, 0), true),
                new BloqueEntrada(true, 1, null, LocalTime.of(7, 30), LocalTime.of(10, 0), true));

        List<Intervalo> libres = ProyectorDisponibilidad.intervalosLibres(bloques, LUNES_08, LocalDate.of(2026, 10, 26));

        assertEquals(1, libres.size());
        assertEquals(LUNES_08, libres.get(0).inicio());
    }

    // ---- ComparadorPlanes -------------------------------------------------

    private SesionPlanificada sesion(int unidad, int dia, int hora) {
        LocalDateTime inicio = LocalDateTime.of(2026, 10, dia, hora, 0);
        return new SesionPlanificada(1, unidad, 10, inicio, inicio.plusHours(2), 3);
    }

    @Test
    void elComparadorDetectaSesionesAgregadasEliminadasYSinCambios() {
        List<SesionPlanificada> anterior = List.of(sesion(1, 27, 18), sesion(1, 28, 18), sesion(2, 29, 18));
        // se mantiene la del 27, la del 28 se mueve al 30, la unidad 2 queda igual
        List<SesionPlanificada> nuevo = List.of(sesion(1, 27, 18), sesion(1, 30, 18), sesion(2, 29, 18));

        ComparadorPlanes.Comparacion cambios = ComparadorPlanes.comparar(anterior, nuevo);

        assertEquals(2, cambios.sinCambios());
        assertEquals(1, cambios.agregadas().size());
        assertEquals(30, cambios.agregadas().get(0).inicio().getDayOfMonth());
        assertEquals(1, cambios.eliminadas().size());
        assertEquals(28, cambios.eliminadas().get(0).inicio().getDayOfMonth());
    }

    @Test
    void dosPlanesIgualesNoTienenCambios() {
        List<SesionPlanificada> plan = List.of(sesion(1, 27, 18), sesion(2, 28, 18));

        ComparadorPlanes.Comparacion cambios = ComparadorPlanes.comparar(plan, plan);

        assertTrue(cambios.agregadas().isEmpty());
        assertTrue(cambios.eliminadas().isEmpty());
        assertEquals(2, cambios.sinCambios());
    }
}
