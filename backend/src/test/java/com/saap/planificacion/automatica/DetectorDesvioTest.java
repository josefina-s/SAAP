package com.saap.planificacion.automatica;

import com.saap.planificacion.automatica.DetectorDesvio.Accion;
import com.saap.planificacion.automatica.DetectorDesvio.ActividadDelPlan;
import com.saap.planificacion.automatica.DetectorDesvio.Decision;
import com.saap.planificacion.automatica.DetectorDesvio.Parametros;
import com.saap.planificacion.model.EstadoActividad;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// Detector de desvio (Fase B, paso 3.2): clase pura, "hoy" entra como dato. Referencia de los tests:
// hoy = jueves 29/10/2026; la ventana son los 3 dias cerrados anteriores (26, 27 y 28/10).
class DetectorDesvioTest {

    private static final LocalDate HOY = LocalDate.of(2026, 10, 29);
    private static final LocalDateTime PLAN_CREADO = LocalDateTime.of(2026, 10, 20, 9, 0);
    private static final Parametros PARAMETROS = new Parametros(3, 0.30, 2, 60, 1);

    private final DetectorDesvio detector = new DetectorDesvio();

    // Actividad de "minutos" minutos que termina el "dia" a las 20:00 (hora local).
    private ActividadDelPlan act(EstadoActividad estado, int dia, int minutos) {
        LocalDateTime fin = LocalDateTime.of(2026, 10, dia, 20, 0);
        return new ActividadDelPlan(estado, fin, minutos);
    }

    private Decision decidir(List<ActividadDelPlan> actividades, LocalDateTime referencia, int automaticasHoy) {
        return detector.decidir(actividades, referencia, HOY, PARAMETROS, automaticasHoy);
    }

    @Test
    void unaSolaActividadCortaNoDispara() {
        // 1 actividad de 50 minutos: ni 2 actividades ni 60 minutos planificados.
        Decision decision = decidir(List.of(act(EstadoActividad.NO_CUMPLIDA, 27, 50)), PLAN_CREADO, 0);

        assertThat(decision.accion()).isEqualTo(Accion.NADA);
    }

    @Test
    void unaSolaActividadDeAlMenos60MinutosSiDispara() {
        // La regla es "2 actividades O 60 minutos": una sesion larga que se pierde alcanza.
        Decision decision = decidir(List.of(act(EstadoActividad.NO_CUMPLIDA, 27, 90)), PLAN_CREADO, 0);

        assertThat(decision.accion()).isEqualTo(Accion.REPLANIFICAR);
    }

    @Test
    void dosIncumplidasDeTresDisparanYGuardanLasMetricas() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 60),
            act(EstadoActividad.PENDIENTE, 27, 60),   // pendiente vencida: cuenta como incumplida
            act(EstadoActividad.CUMPLIDA, 28, 60));

        Decision decision = decidir(actividades, PLAN_CREADO, 0);

        assertThat(decision.accion()).isEqualTo(Accion.REPLANIFICAR);
        assertThat(decision.actividadesPlanificadas()).isEqualTo(3);
        assertThat(decision.actividadesIncumplidas()).isEqualTo(2);
        assertThat(decision.minutosPlanificados()).isEqualTo(180);
        assertThat(decision.minutosIncumplidos()).isEqualTo(120);
        assertThat(decision.proporcion()).isBetween(0.66, 0.67);
        assertThat(decision.razon()).contains("2 de 3");
    }

    @Test
    void conMenosDelUmbralNoDispara() {
        // 1 incumplida de 4 (25 %).
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 30),
            act(EstadoActividad.CUMPLIDA, 27, 30),
            act(EstadoActividad.CUMPLIDA, 27, 30),
            act(EstadoActividad.CUMPLIDA, 28, 30));

        assertThat(decidir(actividades, PLAN_CREADO, 0).accion()).isEqualTo(Accion.NADA);
    }

    @Test
    void justoEnElUmbralDispara() {
        // 30 de 100 minutos incumplidos (30 %).
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 30),
            act(EstadoActividad.CUMPLIDA, 27, 70));

        assertThat(decidir(actividades, PLAN_CREADO, 0).accion()).isEqualTo(Accion.REPLANIFICAR);
    }

    @Test
    void lasFaltasAnterioresALaUltimaReplanificacionNoVuelvenADisparar() {
        // El caso del bucle: se replanifico el 28/10 a las 10:00. Las faltas del 26 y 27 ya se atendieron;
        // al dia siguiente solo quedan las de despues de esa referencia (y estan cumplidas).
        LocalDateTime replanificada = LocalDateTime.of(2026, 10, 28, 10, 0);
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 60),
            act(EstadoActividad.NO_CUMPLIDA, 27, 60),
            act(EstadoActividad.CUMPLIDA, 28, 60));

        Decision decision = decidir(actividades, replanificada, 0);

        assertThat(decision.accion()).isEqualTo(Accion.NADA);
        assertThat(decision.actividadesPlanificadas()).isEqualTo(1);
    }

    @Test
    void lasReprogramadasNoCuentanNiComoIncumplidasNiComoPlanificadas() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.REPROGRAMADA, 26, 60),
            act(EstadoActividad.REPROGRAMADA, 27, 60),
            act(EstadoActividad.CUMPLIDA, 28, 60));

        Decision decision = decidir(actividades, PLAN_CREADO, 0);

        assertThat(decision.accion()).isEqualTo(Accion.NADA);
        assertThat(decision.actividadesPlanificadas()).isEqualTo(1);
        assertThat(decision.minutosPlanificados()).isEqualTo(60);
    }

    @Test
    void noDisparaDosVecesElMismoDia() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 60), act(EstadoActividad.NO_CUMPLIDA, 27, 60));

        assertThat(decidir(actividades, PLAN_CREADO, 0).accion()).isEqualTo(Accion.REPLANIFICAR);
        assertThat(decidir(actividades, PLAN_CREADO, 1).accion()).isEqualTo(Accion.NADA);
    }

    @Test
    void conTodoCumplidoNoDispara() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.CUMPLIDA, 26, 60), act(EstadoActividad.CUMPLIDA, 27, 60), act(EstadoActividad.CUMPLIDA, 28, 60));

        assertThat(decidir(actividades, PLAN_CREADO, 0).accion()).isEqualTo(Accion.NADA);
    }

    @Test
    void soloMiraLosDiasCerradosDeLaVentana() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 25, 60),   // 4 dias atras: fuera de la ventana de 3
            act(EstadoActividad.PENDIENTE, 29, 60),     // hoy: todavia se puede cumplir
            act(EstadoActividad.PENDIENTE, 30, 60));    // futuro

        Decision decision = decidir(actividades, PLAN_CREADO, 0);

        assertThat(decision.accion()).isEqualTo(Accion.NADA);
        assertThat(decision.actividadesPlanificadas()).isZero();
    }

    @Test
    void esDeterminista() {
        List<ActividadDelPlan> actividades = List.of(
            act(EstadoActividad.NO_CUMPLIDA, 26, 60), act(EstadoActividad.CUMPLIDA, 27, 45), act(EstadoActividad.NO_CUMPLIDA, 28, 30));

        assertThat(decidir(actividades, PLAN_CREADO, 0)).isEqualTo(decidir(actividades, PLAN_CREADO, 0));
    }
}
