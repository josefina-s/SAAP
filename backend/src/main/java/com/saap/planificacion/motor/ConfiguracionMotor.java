package com.saap.planificacion.motor;

// Parametros ajustables del motor. Estan juntos para poder cambiarlos
// (o probar otros valores en los tests) sin tocar el algoritmo. En la
// aplicacion se leen de application.yml, seccion saap.planificador
// (ver PlanificadorProperties).
//
// horasBaseUnidad: horas que lleva estudiar una unidad de dificultad media
//                  si no se avanzo nada y el estudiante no cargo una estimacion.
// factorDificultadMin / Max: multiplicador de las horas segun la dificultad de la
//                  materia; crece de forma lineal de dificultad 1 (min) a 5 (max).
// repasoFinalDias: cantidad de ultimos dias antes de la evaluacion que se dedican a repasar.
// repasoProporcion: que parte del trabajo de cada unidad es repaso (0,2 = 20 %).
// maxMateriasPorDia: cuantas materias, como maximo, se estudian el mismo dia.
// sesionMinMinutos / sesionMaxMinutos: duracion permitida de cada sesion.
// umbralAjustado: si lo necesario supera esta fraccion de lo disponible, el plan queda "ajustado".
// sesionesSemanaMin / Max: veces por semana que se estudia cada materia en el plan por aprendizaje.
// repasoUnidadDias1 / 2: cuantos dias despues de estudiar una unidad se programan sus dos repasos cortos.
// repasoMinMinutos / MaxMinutos: duracion de esos repasos (el primero dura el maximo, el segundo el minimo).
// periodoAprendizajeDias: largo del plan por aprendizaje si el estudiante no indica fecha de fin.
// horizonteMaxDias: el plan nunca mira mas lejos que esta cantidad de dias.
// congelamientoHoras: al replanificar, las actividades que empiezan dentro de estas horas (o ya
//                  empezaron) no se mueven.
// cumplidoMaxSesionMin: tope de minutos que cuenta cada sesion real al calcular lo ya estudiado
//                  (una sesion olvidada abierta no infla el cumplido). No cambia lo que se guarda.
public record ConfiguracionMotor(
        double horasBaseUnidad,
        double factorDificultadMin,
        double factorDificultadMax,
        int repasoFinalDias,
        double repasoProporcion,
        int maxMateriasPorDia,
        int sesionMinMinutos,
        int sesionMaxMinutos,
        double umbralAjustado,
        int sesionesSemanaMin,
        int sesionesSemanaMax,
        int repasoUnidadDias1,
        int repasoUnidadDias2,
        int repasoMinMinutos,
        int repasoMaxMinutos,
        int periodoAprendizajeDias,
        int horizonteMaxDias,
        int congelamientoHoras,
        int cumplidoMaxSesionMin) {

    public static ConfiguracionMotor porDefecto() {
        return new ConfiguracionMotor(6.0, 0.8, 1.4, 2, 0.2, 3, 30, 120, 0.85, 2, 3, 3, 10, 20, 30, 28, 120, 2, 240);
    }

    // 0,8 con dificultad 1; 1,1 con 3; 1,4 con 5. Sin dato de dificultad no se ajusta (1,0).
    public double factorDificultad(Integer dificultad) {
        if (dificultad == null) {
            return 1.0;
        }
        int d = Math.max(1, Math.min(5, dificultad));
        return factorDificultadMin + (factorDificultadMax - factorDificultadMin) * (d - 1) / 4.0;
    }

    // Minutos que faltan para terminar una unidad. El total son las horas de la unidad (la
    // estimacion del estudiante o las horas base) por el factor de dificultad. Lo ya hecho es el
    // MAYOR entre lo que dice el progreso que cargo el estudiante y los minutos reales de estudio
    // (no se suman: el progreso ya puede incluir esas sesiones). Se redondea hacia arriba a
    // multiplos de 30 minutos; 0 si ya no falta nada.
    public int minutosPendientes(EntradaMotor.UnidadEntrada unidad, Integer dificultad) {
        double horas = unidad.horasEstimadas() != null ? unidad.horasEstimadas() : horasBaseUnidad;
        double total = horas * 60 * factorDificultad(dificultad);
        double hecho = Math.max(total * unidad.progreso() / 100.0, unidad.minutosReales());
        return Math.max(0, (int) (Math.ceil((total - hecho) / 30.0) * 30));
    }
}
