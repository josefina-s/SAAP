package com.saap.estudio.service;

// Reglas del pomodoro: 4 bloques de concentracion (25 minutos por defecto),
// cada uno seguido de un descanso (5 minutos por defecto), salvo el ultimo:
// al terminar el cuarto bloque el pomodoro esta completo y no hay descanso.
//
//   25 estudio + 5 descanso, 25 + 5, 25 + 5, 25 estudio  =  115 minutos en total
//
// Los descansos no cuentan como estudio, y el tiempo de una sesion pomodoro
// nunca pasa del total del pomodoro completo (si el estudiante se olvida de
// finalizarla, no se le suma tiempo de mas).
public final class CalculoPomodoro {

    public static final int BLOQUES = 4;
    public static final int TRABAJO_POR_DEFECTO = 25;
    public static final int DESCANSO_POR_DEFECTO = 5;

    private CalculoPomodoro() {
    }

    // Duracion del pomodoro completo: 4 bloques de trabajo y 3 descansos.
    public static long minutosTotalesMaximos(int trabajoMinutos, int descansoMinutos) {
        return (long) BLOQUES * trabajoMinutos + (long) (BLOQUES - 1) * descansoMinutos;
    }

    // Cuanto del tiempo transcurrido fue descanso. Cada ciclo completo
    // (trabajo + descanso) aporta un descanso entero. Del ciclo que queda a
    // medias, es descanso lo que pasa del bloque de trabajo; el ultimo ciclo
    // no tiene descanso.
    // Ejemplo con 25 + 5: a los 60 minutos hay 2 ciclos completos = 10 de
    // descanso; a los 28 minutos ya empezo el descanso = 3 de descanso.
    public static long minutosDeDescanso(long minutosTotales, int trabajoMinutos, int descansoMinutos) {
        long total = Math.min(minutosTotales, minutosTotalesMaximos(trabajoMinutos, descansoMinutos));
        long ciclo = (long) trabajoMinutos + descansoMinutos;
        long ciclosCompletos = Math.min(total / ciclo, BLOQUES - 1);
        long resto = total - ciclosCompletos * ciclo;
        boolean esElUltimoBloque = ciclosCompletos == BLOQUES - 1;
        long descansoDelResto = esElUltimoBloque ? 0 : Math.max(0, resto - trabajoMinutos);
        return ciclosCompletos * descansoMinutos + descansoDelResto;
    }
}
