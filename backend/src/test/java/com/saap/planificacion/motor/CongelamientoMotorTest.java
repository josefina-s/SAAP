package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;
import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Ventana de congelamiento (Fase A, paso 2): al replanificar, lo que ya empezo o empieza dentro de las
// proximas horas no se mueve. El motor lo recibe como "sesiones fijas".
// Referencia: lunes 26/10/2026. Disponibilidad de 18:00 a 20:00 todos los dias.
class CongelamientoMotorTest {

    private final MotorPlanificacion motor = new MotorPlanificacion();

    private List<BloqueEntrada> bloques() {
        List<BloqueEntrada> bloques = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            bloques.add(new BloqueEntrada(true, dia, null, LocalTime.of(18, 0), LocalTime.of(20, 0), true));
        }
        return bloques;
    }

    // Unidad de 3 h estimadas, dificultad 3: 210 minutos. Parcial el viernes 30/10.
    private MateriaEntrada algebra() {
        return new MateriaEntrada(1, "Algebra", 3, List.of(new UnidadEntrada(11, "Matrices", 0, 0, 3.0)),
                List.of(new EvaluacionEntrada(101, "Parcial", LocalDate.of(2026, 10, 30), 5)));
    }

    private SesionPlanificada fija(LocalDateTime inicio, int minutos, TipoActividad tipo) {
        return new SesionPlanificada(1, 11, 101, inicio, inicio.plusMinutes(minutos), 3, tipo, null);
    }

    private long minutos(SesionPlanificada s) {
        return Duration.between(s.inicio(), s.fin()).toMinutes();
    }

    @Test
    void lasSesionesFijasNoSeSolapanConLasNuevasYSusMinutosSeDescuentan() {
        // 17:30: la sesion de 18:00 a 19:00 empieza dentro de las proximas 2 horas, esta congelada.
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 17, 30);
        SesionPlanificada fija = fija(LocalDateTime.of(2026, 10, 26, 18, 0), 60, TipoActividad.ESTUDIO);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloques(), 120, List.of(fija)));

        assertTrue(resultado.sesiones().contains(fija), "la fija se devuelve tal cual");
        // El resto se planifica desde ahora + 2 h (19:30): ninguna nueva se solapa con la fija ni arranca antes.
        for (SesionPlanificada s : resultado.sesiones()) {
            if (!s.equals(fija)) {
                assertFalse(s.inicio().isBefore(LocalDateTime.of(2026, 10, 26, 19, 30)), "nueva antes de la ventana: " + s);
            }
        }
        // Se descuentan los 60 minutos fijos: de los 210 de la unidad quedan 150 por ubicar.
        assertEquals(210, resultado.totalMinutos());
        assertEquals(150, resultado.sesiones().stream().filter(s -> !s.equals(fija)).mapToLong(this::minutos).sum());
    }

    @Test
    void laSesionEnCursoQuedaFijaYLaNuevaArrancaDespuesDeLaVentana() {
        // 18:20: la sesion de 18:00 a 19:30 ya empezo y no termino.
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 18, 20);
        SesionPlanificada enCurso = fija(LocalDateTime.of(2026, 10, 26, 18, 0), 90, TipoActividad.ESTUDIO);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloques(), 120, List.of(enCurso)));

        assertTrue(resultado.sesiones().contains(enCurso));
        // 18:20 + 2 h = 20:20: lo que queda de hoy no se usa, lo nuevo arranca el martes a las 18:00.
        SesionPlanificada primeraNueva = resultado.sesiones().stream().filter(s -> !s.equals(enCurso)).findFirst().get();
        assertEquals(LocalDateTime.of(2026, 10, 27, 18, 0), primeraNueva.inicio());
        assertEquals(210, resultado.totalMinutos());
    }

    @Test
    void sinSesionesFijasNiVentanaElMotorSeComportaComoAntes() {
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 17, 30);
        ResultadoMotor a = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, List.of(algebra()), bloques()));
        ResultadoMotor b = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloques(), 0, List.of()));

        assertEquals(a.sesiones(), b.sesiones());
        assertEquals(LocalDateTime.of(2026, 10, 26, 18, 0), a.sesiones().get(0).inicio()); // generar: sin ventana
    }

    @Test
    void lasSesionesFijasCuentanParaElTopeDiario() {
        // Tope de 90 minutos por dia: la fija del lunes (60) deja 30 para el resto del lunes.
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 16, 0);
        SesionPlanificada fija = fija(LocalDateTime.of(2026, 10, 26, 17, 0), 60, TipoActividad.ESTUDIO);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, 90, null,
                List.of(algebra()), bloques(), 120, List.of(fija)));

        long delLunes = resultado.sesiones().stream()
                .filter(s -> s.inicio().toLocalDate().equals(LocalDate.of(2026, 10, 26))).mapToLong(this::minutos).sum();
        assertTrue(delLunes <= 90, "el lunes suma " + delLunes);
    }

    @Test
    void porAprendizajeTambienRespetaLasSesionesFijas() {
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 17, 30);
        SesionPlanificada fija = fija(LocalDateTime.of(2026, 10, 26, 18, 0), 60, TipoActividad.ESTUDIO);
        MateriaEntrada materia = new MateriaEntrada(1, "Algebra", 3, List.of(new UnidadEntrada(11, "Matrices", 0, 0, 3.0)), List.of());

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.APRENDIZAJE, null, LocalDate.of(2026, 11, 8), null, null,
                List.of(materia), bloques(), 120, List.of(fija)));

        assertTrue(resultado.sesiones().contains(fija));
        assertEquals(210, resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.ESTUDIO).mapToLong(this::minutos).sum());
        for (SesionPlanificada s : resultado.sesiones()) {
            if (!s.equals(fija)) {
                assertFalse(s.inicio().isBefore(LocalDateTime.of(2026, 10, 26, 19, 30)));
            }
        }
    }

    @Test
    void conSesionesFijasElMotorSigueSiendoDeterminista() {
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 26, 17, 30);
        SesionPlanificada fija = fija(LocalDateTime.of(2026, 10, 26, 18, 0), 60, TipoActividad.ESTUDIO);
        EntradaMotor entrada = new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloques(), 120, List.of(fija));

        assertEquals(motor.planificar(entrada).sesiones(), motor.planificar(entrada).sesiones());
    }

    // ---- Medianoche (Fase B, paso 0): el congelamiento no puede dejar al plan sin su ultimo dia ----

    // Disponibilidad de noche: de 22:00 a 23:59 todos los dias.
    private List<BloqueEntrada> bloquesDeNoche() {
        List<BloqueEntrada> bloques = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            bloques.add(new BloqueEntrada(true, dia, null, LocalTime.of(22, 0), LocalTime.of(23, 59), true));
        }
        return bloques;
    }

    @Test
    void conElExamenDeManianaElInicioNoPasaAlDiaSiguiente() {
        // Jueves 29/10 22:30 y parcial el viernes 30/10: ahora + 2 h seria el viernes 00:30 (ya sin dias de estudio).
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 29, 22, 30);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloquesDeNoche(), 120, List.of()));

        assertFalse(resultado.sesiones().isEmpty(), "tiene que quedar estudio para hoy");
        for (SesionPlanificada s : resultado.sesiones()) {
            assertEquals(LocalDate.of(2026, 10, 29), s.inicio().toLocalDate(), "sesion fuera del ultimo dia: " + s);
            assertFalse(s.inicio().isBefore(ahora), "sesion en el pasado: " + s);
        }
    }

    @Test
    void conElUltimoDiaDelPlanPorAprendizajeElInicioNoPasaAlDiaSiguiente() {
        // El plan termina el 29/10 (fecha_fin) y son las 22:30: ahora + 2 h cae despues del ultimo dia.
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 29, 22, 30);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.APRENDIZAJE, null, LocalDate.of(2026, 10, 29), null, null,
                List.of(algebra()), bloquesDeNoche(), 120, List.of()));

        assertFalse(resultado.sesiones().isEmpty(), "tiene que quedar estudio para hoy");
        resultado.sesiones().forEach(s -> assertEquals(LocalDate.of(2026, 10, 29), s.inicio().toLocalDate()));
    }

    @Test
    void siElCongelamientoNoCruzaElUltimoDiaElInicioSigueDespuesDeLaVentana() {
        // Examen el viernes y es jueves 18:30: ahora + 2 h (20:30) sigue siendo jueves, se respeta la ventana.
        LocalDateTime ahora = LocalDateTime.of(2026, 10, 29, 18, 30);

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(ahora, TipoPlan.POR_EXAMEN, null, null, null, null,
                List.of(algebra()), bloques(), 120, List.of()));

        for (SesionPlanificada s : resultado.sesiones()) {
            assertFalse(s.inicio().isBefore(LocalDateTime.of(2026, 10, 29, 20, 30)), "dentro de la ventana: " + s);
        }
    }
}
