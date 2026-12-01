package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Plan por APRENDIZAJE (Fase A, paso 3): una unidad que ya se estudio sigue teniendo sus repasos a
// +3 y +10 dias del ultimo estudio real, aunque en esta corrida no haya nada que estudiar de ella.
// Referencia: lunes 26/10/2026 09:00, disponibilidad de 18:00 a 20:00 todos los dias.
class RepasosEstudiadasMotorTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 10, 26, 9, 0);
    private final MotorPlanificacion motor = new MotorPlanificacion();

    private List<BloqueEntrada> bloques() {
        List<BloqueEntrada> bloques = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            bloques.add(new BloqueEntrada(true, dia, null, LocalTime.of(18, 0), LocalTime.of(20, 0), true));
        }
        return bloques;
    }

    // Unidad 11 ya estudiada del todo (reales de sobra), por ultima vez en "estudiada"; "repasosHechos" repasos ya cumplidos.
    private ResultadoMotor planificar(LocalDateTime estudiada, int repasosHechos, LocalDate fin) {
        UnidadEntrada unidad = new UnidadEntrada(11, "Matrices", 0, 500, 3.0, estudiada, repasosHechos);
        MateriaEntrada materia = new MateriaEntrada(1, "Algebra", 3, List.of(unidad), List.of());
        return motor.planificar(new EntradaMotor(AHORA, TipoPlan.APRENDIZAJE, null, fin, null, null, List.of(materia), bloques()));
    }

    private List<SesionPlanificada> repasos(ResultadoMotor resultado) {
        return resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.REPASO && Integer.valueOf(11).equals(s.unidadId())).toList();
    }

    @Test
    void unaUnidadEstudiadaHace5DiasConservaSuSegundoRepasoYAgendaElAtrasado() {
        // Estudiada el 21/10: el primer repaso era el 24/10 (ya paso) y el segundo es el 31/10.
        ResultadoMotor resultado = planificar(LocalDateTime.of(2026, 10, 21, 20, 0), 0, LocalDate.of(2026, 11, 15));

        List<SesionPlanificada> repasos = repasos(resultado);
        assertEquals(2, repasos.size(), "repasos: " + repasos);
        // el atrasado se agenda pronto (primer hueco desde ahora), el segundo cerca de su fecha
        assertEquals(LocalDate.of(2026, 10, 26), repasos.get(0).inicio().toLocalDate());
        long dias = ChronoUnit.DAYS.between(LocalDate.of(2026, 10, 21), repasos.get(1).inicio().toLocalDate());
        assertTrue(dias >= 8 && dias <= 13, "segundo repaso a " + dias + " dias del estudio");
        assertEquals(30, ChronoUnit.MINUTES.between(repasos.get(0).inicio(), repasos.get(0).fin()));
        assertEquals(20, ChronoUnit.MINUTES.between(repasos.get(1).inicio(), repasos.get(1).fin()));
    }

    @Test
    void unRepasoYaCumplidoNoSeRepite() {
        ResultadoMotor resultado = planificar(LocalDateTime.of(2026, 10, 21, 20, 0), 1, LocalDate.of(2026, 11, 15));

        List<SesionPlanificada> repasos = repasos(resultado);
        assertEquals(1, repasos.size());
        assertEquals(20, ChronoUnit.MINUTES.between(repasos.get(0).inicio(), repasos.get(0).fin())); // queda el de +10
        assertEquals(0, repasos(planificar(LocalDateTime.of(2026, 10, 21, 20, 0), 2, LocalDate.of(2026, 11, 15))).size());
    }

    @Test
    void unRepasoFueraDelPeriodoSeDescarta() {
        // Estudiada el 24/10, periodo hasta el 1/11: el +3 (27/10) entra, el +10 (3/11) no.
        ResultadoMotor resultado = planificar(LocalDateTime.of(2026, 10, 24, 20, 0), 0, LocalDate.of(2026, 11, 1));

        assertEquals(1, repasos(resultado).size());
        assertEquals(30, ChronoUnit.MINUTES.between(repasos(resultado).get(0).inicio(), repasos(resultado).get(0).fin()));
    }

    @Test
    void unaUnidadSinEstudioRealNoGeneraRepasos() {
        // progreso 100 pero ninguna sesion ni actividad cumplida: no hay desde cuando contar
        UnidadEntrada unidad = new UnidadEntrada(11, "Matrices", 100, 0, 3.0, null, 0);
        MateriaEntrada materia = new MateriaEntrada(1, "Algebra", 3, List.of(unidad), List.of());

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(AHORA, TipoPlan.APRENDIZAJE, null, LocalDate.of(2026, 11, 15), null, null,
                List.of(materia), bloques()));

        assertTrue(resultado.sesiones().isEmpty());
    }

    @Test
    void unaUnidadConTrabajoPendienteGeneraSusRepasosAlTerminarDeUbicarla() {
        // Estudiada una vez pero le falta: no hay repasos desde la ultima sesion; salen al terminarla, como antes.
        UnidadEntrada unidad = new UnidadEntrada(11, "Matrices", 0, 100, 3.0, LocalDateTime.of(2026, 10, 21, 20, 0), 0);
        MateriaEntrada materia = new MateriaEntrada(1, "Algebra", 3, List.of(unidad), List.of());

        ResultadoMotor resultado = motor.planificar(new EntradaMotor(AHORA, TipoPlan.APRENDIZAJE, null, LocalDate.of(2026, 11, 22), null, null,
                List.of(materia), bloques()));

        SesionPlanificada ultimoEstudio = resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.ESTUDIO)
                .reduce((a, b) -> b).get();
        for (SesionPlanificada repaso : repasos(resultado)) {
            assertTrue(repaso.inicio().toLocalDate().isAfter(ultimoEstudio.inicio().toLocalDate()), "repaso antes de terminar: " + repaso);
        }
    }

    @Test
    void conRepasosDeUnidadesEstudiadasElMotorSigueSiendoDeterminista() {
        LocalDateTime estudiada = LocalDateTime.of(2026, 10, 21, 20, 0);
        assertEquals(planificar(estudiada, 0, LocalDate.of(2026, 11, 15)).sesiones(),
                planificar(estudiada, 0, LocalDate.of(2026, 11, 15)).sesiones());
    }
}
