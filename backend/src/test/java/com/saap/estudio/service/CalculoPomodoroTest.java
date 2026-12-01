package com.saap.estudio.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Con bloques de 25 minutos de estudio y 5 de descanso (ciclo de 30). El
// pomodoro completo son 4 bloques y 3 descansos: 115 minutos, 100 de estudio.
class CalculoPomodoroTest {

    @Test
    void duranteElPrimerBloqueDeEstudioNoHayDescanso() {
        assertEquals(0, CalculoPomodoro.minutosDeDescanso(0, 25, 5));
        assertEquals(0, CalculoPomodoro.minutosDeDescanso(10, 25, 5));
        assertEquals(0, CalculoPomodoro.minutosDeDescanso(25, 25, 5));
    }

    @Test
    void unDescansoEnCursoCuentaLoQueLlevaTranscurrido() {
        assertEquals(3, CalculoPomodoro.minutosDeDescanso(28, 25, 5));
        assertEquals(5, CalculoPomodoro.minutosDeDescanso(30, 25, 5));
    }

    @Test
    void cadaCicloCompletoAportaUnDescansoEntero() {
        assertEquals(10, CalculoPomodoro.minutosDeDescanso(60, 25, 5));
        assertEquals(10, CalculoPomodoro.minutosDeDescanso(75, 25, 5)); // 2 ciclos + 15 de estudio
        assertEquals(13, CalculoPomodoro.minutosDeDescanso(88, 25, 5)); // 2 ciclos + 28 -> 3 de descanso mas
    }

    @Test
    void funcionaConOtrasConfiguraciones() {
        // 50 de estudio y 10 de descanso: a los 130 minutos hay 2 ciclos (120) y 10 de estudio
        assertEquals(20, CalculoPomodoro.minutosDeDescanso(130, 50, 10));
    }

    @Test
    void elPomodoroCompletoDura115MinutosYTiene100DeEstudio() {
        assertEquals(115, CalculoPomodoro.minutosTotalesMaximos(25, 5));
        assertEquals(15, CalculoPomodoro.minutosDeDescanso(115, 25, 5)); // 3 descansos, el ultimo bloque no tiene
    }

    @Test
    void elUltimoBloqueNoTieneDescanso() {
        assertEquals(15, CalculoPomodoro.minutosDeDescanso(100, 25, 5)); // 3 ciclos (90) + 10 del ultimo bloque
        assertEquals(15, CalculoPomodoro.minutosDeDescanso(114, 25, 5));
    }

    @Test
    void pasadoElPomodoroCompletoNoSeSumaMasTiempo() {
        assertEquals(15, CalculoPomodoro.minutosDeDescanso(500, 25, 5));
    }
}
