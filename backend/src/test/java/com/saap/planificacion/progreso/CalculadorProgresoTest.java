package com.saap.planificacion.progreso;

import com.saap.planificacion.model.EstadoActividad;
import com.saap.planificacion.motor.TipoActividad;
import com.saap.planificacion.progreso.CalculadorProgreso.Actividad;
import com.saap.planificacion.progreso.CalculadorProgreso.EstadoGeneral.Nivel;
import com.saap.planificacion.progreso.CalculadorProgreso.MateriaDato;
import com.saap.planificacion.progreso.CalculadorProgreso.Parametros;
import com.saap.planificacion.progreso.CalculadorProgreso.Resultado;
import com.saap.planificacion.progreso.CalculadorProgreso.Sesion;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// El calculador es puro: "ahora" entra como dato y no hay base ni Spring. Todas las horas son
// locales (Buenos Aires). Hoy es miercoles 4/11/2026 a las 12:00.
class CalculadorProgresoTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 11, 4, 12, 0);
    private static final Parametros PARAMETROS = new Parametros(0.90, 0.70, 10);
    private static final int ALGEBRA = 1;
    private static final int FISICA = 2;

    private int siguienteId = 1;

    // Una actividad de 60 minutos que termina en el dia indicado de noviembre a las 11:00.
    private Actividad actividad(int diaDeNoviembre, EstadoActividad estado) {
        return actividad(ALGEBRA, diaDeNoviembre, estado, TipoActividad.ESTUDIO, 60);
    }

    private Actividad actividad(int materiaId, int diaDeNoviembre, EstadoActividad estado, TipoActividad tipo, int minutos) {
        LocalDateTime fin = LocalDateTime.of(2026, 11, diaDeNoviembre, 11, 0);
        LocalDateTime fechaEstado = estado == EstadoActividad.PENDIENTE ? null : fin;
        return new Actividad(siguienteId++, materiaId, "Unidad", tipo, estado, fin.minusMinutes(minutos), fin, fechaEstado, null);
    }

    private List<MateriaDato> materias() {
        return List.of(
            new MateriaDato(ALGEBRA, "Algebra", List.of(50, 100), List.of(LocalDate.of(2026, 11, 20))),
            new MateriaDato(FISICA, "Fisica", List.of(), List.of()));
    }

    private Resultado calcular(List<Actividad> actividades, List<Sesion> sesiones) {
        return CalculadorProgreso.calcular(AHORA, PARAMETROS, actividades, sesiones, materias());
    }

    // ---- Estado general y umbrales ----

    @Test
    void sinActividadesVencidasNoHayPorcentaje() {
        Resultado r = calcular(List.of(actividad(5, EstadoActividad.PENDIENTE)), List.of());

        assertThat(r.general().nivel()).isEqualTo(Nivel.SIN_VENCIDAS);
        assertThat(r.general().porcentaje()).isNull();
    }

    @Test
    void unaActividadDeHoyQueTerminaDespuesDeAhoraTodaviaNoCuenta() {
        // Termina hoy a las 13:00 y son las 12:00.
        Actividad deHoy = new Actividad(1, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.PENDIENTE,
            LocalDateTime.of(2026, 11, 4, 12, 0), LocalDateTime.of(2026, 11, 4, 13, 0), null, null);

        assertThat(calcular(List.of(deHoy), List.of()).general().nivel()).isEqualTo(Nivel.SIN_VENCIDAS);
    }

    @Test
    void justoNoventaPorcientoEstaAlDia() {
        Actividad a = actividad(ALGEBRA, 3, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 100);
        Resultado r = calcular(List.of(a), List.of(new Sesion(a.id(), 90)));

        assertThat(r.general().nivel()).isEqualTo(Nivel.AL_DIA);
        assertThat(r.general().porcentaje()).isEqualTo(90);
    }

    @Test
    void ochentaYNueveEstaAlgoAtrasado() {
        Actividad a = actividad(ALGEBRA, 3, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 100);

        assertThat(calcular(List.of(a), List.of(new Sesion(a.id(), 89))).general().nivel()).isEqualTo(Nivel.ALGO_ATRASADO);
    }

    @Test
    void justoSetentaPorcientoEstaAlgoAtrasadoYMenosEstaAtrasado() {
        Actividad a = actividad(ALGEBRA, 3, EstadoActividad.NO_CUMPLIDA, TipoActividad.ESTUDIO, 100);

        assertThat(calcular(List.of(a), List.of(new Sesion(a.id(), 70))).general().nivel()).isEqualTo(Nivel.ALGO_ATRASADO);
        assertThat(calcular(List.of(a), List.of(new Sesion(a.id(), 69))).general().nivel()).isEqualTo(Nivel.ATRASADO);
    }

    @Test
    void sinNingunMinutoRealEstaAtrasadoConCeroPorciento() {
        Resultado r = calcular(List.of(actividad(3, EstadoActividad.NO_CUMPLIDA)), List.of());

        assertThat(r.general().nivel()).isEqualTo(Nivel.ATRASADO);
        assertThat(r.general().porcentaje()).isZero();
        assertThat(r.general().minutosPlanificados()).isEqualTo(60);
        assertThat(r.general().minutosRealizados()).isZero();
    }

    @Test
    void unaPendienteVencidaCuentaComoPlanificada() {
        // El barrido todavia no la marco: igual ya paso y no se estudio.
        assertThat(calcular(List.of(actividad(3, EstadoActividad.PENDIENTE)), List.of()).general().nivel())
            .isEqualTo(Nivel.ATRASADO);
    }

    // ---- REPROGRAMADA ----

    @Test
    void lasReprogramadasNoCuentanComoPlanificadas() {
        Actividad cumplida = actividad(3, EstadoActividad.CUMPLIDA);
        Actividad reprogramada = actividad(2, EstadoActividad.REPROGRAMADA);
        Resultado r = calcular(List.of(cumplida, reprogramada), List.of(new Sesion(cumplida.id(), 60)));

        assertThat(r.general().minutosPlanificados()).isEqualTo(60);
        assertThat(r.general().nivel()).isEqualTo(Nivel.AL_DIA);
        assertThat(r.general().porcentaje()).isEqualTo(100);
    }

    @Test
    void unaSesionDeUnaActividadReprogramadaVaAEstudioFueraDelPlanYNoAlPorcentaje() {
        Actividad cumplida = actividad(3, EstadoActividad.CUMPLIDA);
        Actividad reprogramada = actividad(2, EstadoActividad.REPROGRAMADA);
        Resultado r = calcular(List.of(cumplida, reprogramada),
            List.of(new Sesion(cumplida.id(), 60), new Sesion(reprogramada.id(), 25)));

        assertThat(r.general().minutosRealizados()).isEqualTo(60);
        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(25);
    }

    // ---- Estudio fuera del plan ----

    @Test
    void unaSesionManualSinActividadVaAEstudioFueraDelPlan() {
        Actividad a = actividad(3, EstadoActividad.CUMPLIDA);
        Resultado r = calcular(List.of(a), List.of(new Sesion(a.id(), 60), new Sesion(null, 40)));

        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(40);
        assertThat(r.general().minutosRealizados()).isEqualTo(60);
    }

    @Test
    void unaSesionDeUnaActividadQueNoEsDeEstePlanVaAFuera() {
        Actividad a = actividad(3, EstadoActividad.CUMPLIDA);
        Resultado r = calcular(List.of(a), List.of(new Sesion(9999, 30)));

        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(30);
        assertThat(r.general().minutosRealizados()).isZero();
    }

    @Test
    void ningunaSesionSeCuentaDosVeces() {
        Actividad a = actividad(3, EstadoActividad.CUMPLIDA);
        Actividad reprogramada = actividad(2, EstadoActividad.REPROGRAMADA);
        List<Sesion> sesiones = List.of(new Sesion(a.id(), 45), new Sesion(a.id(), 15), new Sesion(reprogramada.id(), 20),
            new Sesion(null, 10), new Sesion(9999, 5));
        Resultado r = calcular(List.of(a, reprogramada), sesiones);

        int totalDeLasSesiones = 45 + 15 + 20 + 10 + 5;
        assertThat(r.general().minutosRealizados() + r.estudioFueraDelPlanMinutos()).isEqualTo(totalDeLasSesiones);
        assertThat(r.general().minutosRealizados()).isEqualTo(60);
        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(35);
    }

    @Test
    void unaSesionDeUnaPendienteQueTodaviaNoVencioVaAFueraDelPlanYSoloAhi() {
        // Estudio adelantado sobre una actividad que sigue PENDIENTE y no vencio: no esta en la base de la
        // comparacion, asi que la sesion no se pierde: va a "fuera del plan", y solo ahi.
        Actividad futura = actividad(8, EstadoActividad.PENDIENTE);
        Resultado r = calcular(List.of(futura), List.of(new Sesion(futura.id(), 30)));

        assertThat(r.general().minutosRealizados()).isZero();
        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(30);
        assertThat(r.general().nivel()).isEqualTo(Nivel.SIN_VENCIDAS);
    }

    // ---- Estudiar "ahora" una actividad del dia (CUMPLIDA aunque su horario no haya vencido) ----

    // Hoy a las 18:00-19:00, y son las 12:00: el horario no vencio.
    private Actividad cumplidaDeEstaTarde() {
        return new Actividad(900, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.CUMPLIDA,
            LocalDateTime.of(2026, 11, 4, 18, 0), LocalDateTime.of(2026, 11, 4, 19, 0), LocalDateTime.of(2026, 11, 4, 12, 0), null);
    }

    @Test
    void unaCumplidaConHorarioFuturoEntraEnLaComparacionConSusMinutosPlanificadosYReales() {
        Actividad cumplida = cumplidaDeEstaTarde();
        Resultado r = calcular(List.of(cumplida), List.of(new Sesion(cumplida.id(), 55)));

        assertThat(r.general().nivel()).isEqualTo(Nivel.AL_DIA);
        assertThat(r.general().minutosPlanificados()).isEqualTo(60);
        assertThat(r.general().minutosRealizados()).isEqualTo(55);
        assertThat(r.general().porcentaje()).isEqualTo(92);
        assertThat(r.estudioFueraDelPlanMinutos()).isZero();
    }

    @Test
    void unaCumplidaConHorarioFuturoTambienSumaALaMateriaYALaSemana() {
        Actividad cumplida = cumplidaDeEstaTarde();
        Resultado r = calcular(List.of(cumplida), List.of(new Sesion(cumplida.id(), 50)));

        assertThat(r.materias().get(0).minutosPlanificados()).isEqualTo(60);
        assertThat(r.materias().get(0).minutosRealizados()).isEqualTo(50);
        assertThat(r.semanas()).hasSize(1);
        assertThat(r.semanas().get(0).semana()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(r.semanas().get(0).minutosPlanificados()).isEqualTo(60);
        assertThat(r.semanas().get(0).minutosRealizados()).isEqualTo(50);
    }

    @Test
    void elEstudioAdelantadoNoSeCuentaEnDosLugares() {
        // Una CUMPLIDA de esta tarde (en la base), una PENDIENTE de manana (fuera de la base) y una sesion manual.
        Actividad cumplida = cumplidaDeEstaTarde();
        Actividad pendienteDeManana = actividad(5, EstadoActividad.PENDIENTE);
        List<Sesion> sesiones = List.of(new Sesion(cumplida.id(), 50), new Sesion(pendienteDeManana.id(), 20), new Sesion(null, 10));
        Resultado r = calcular(List.of(cumplida, pendienteDeManana), sesiones);

        assertThat(r.general().minutosRealizados()).isEqualTo(50);
        assertThat(r.estudioFueraDelPlanMinutos()).isEqualTo(30);
        assertThat(r.general().minutosRealizados() + r.estudioFueraDelPlanMinutos()).isEqualTo(50 + 20 + 10);
    }

    @Test
    void lasPendientesQueTodaviaNoVencieronNoEntranEnLaBase() {
        Actividad cumplida = cumplidaDeEstaTarde();
        Actividad pendiente = actividad(5, EstadoActividad.PENDIENTE);
        Resultado r = calcular(List.of(cumplida, pendiente), List.of());

        assertThat(r.general().minutosPlanificados()).isEqualTo(60); // solo la cumplida
    }

    // ---- Contadores ----

    @Test
    void losContadoresSeparanEstudioYRepaso() {
        List<Actividad> actividades = List.of(
            actividad(ALGEBRA, 1, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 60),
            actividad(ALGEBRA, 2, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 60),
            actividad(ALGEBRA, 2, EstadoActividad.CUMPLIDA, TipoActividad.REPASO, 30),
            actividad(ALGEBRA, 3, EstadoActividad.NO_CUMPLIDA, TipoActividad.REPASO, 30),
            actividad(ALGEBRA, 3, EstadoActividad.REPROGRAMADA, TipoActividad.ESTUDIO, 60),
            actividad(ALGEBRA, 6, EstadoActividad.PENDIENTE, TipoActividad.ESTUDIO, 60),
            actividad(ALGEBRA, 7, EstadoActividad.PENDIENTE, TipoActividad.REPASO, 30));
        Resultado r = calcular(actividades, List.of());

        assertThat(r.contadores().cumplidas().estudio()).isEqualTo(2);
        assertThat(r.contadores().cumplidas().repaso()).isEqualTo(1);
        assertThat(r.contadores().noCumplidas().estudio()).isZero();
        assertThat(r.contadores().noCumplidas().repaso()).isEqualTo(1);
        assertThat(r.contadores().reprogramadas().estudio()).isEqualTo(1);
        assertThat(r.contadores().reprogramadas().repaso()).isZero();
        assertThat(r.contadores().pendientes().estudio()).isEqualTo(1);
        assertThat(r.contadores().pendientes().repaso()).isEqualTo(1);
    }

    // ---- Por materia ----

    @Test
    void elProgresoPorMateriaUsaSusMinutosSinReprogramadasYElPromedioDeSusUnidades() {
        Actividad algebra = actividad(ALGEBRA, 3, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 60);
        Actividad algebraReprogramada = actividad(ALGEBRA, 2, EstadoActividad.REPROGRAMADA, TipoActividad.ESTUDIO, 60);
        Actividad fisica = actividad(FISICA, 3, EstadoActividad.NO_CUMPLIDA, TipoActividad.ESTUDIO, 120);
        Resultado r = calcular(List.of(algebra, algebraReprogramada, fisica), List.of(new Sesion(algebra.id(), 30)));

        assertThat(r.materias()).hasSize(2);
        var a = r.materias().get(0);
        assertThat(a.materiaNombre()).isEqualTo("Algebra");
        assertThat(a.minutosPlanificados()).isEqualTo(60);
        assertThat(a.minutosRealizados()).isEqualTo(30);
        assertThat(a.porcentaje()).isEqualTo(50);
        assertThat(a.progresoUnidades()).isEqualTo(75);
        var f = r.materias().get(1);
        assertThat(f.minutosPlanificados()).isEqualTo(120);
        assertThat(f.progresoUnidades()).isNull();
    }

    @Test
    void laProximaEvaluacionTraeLosDiasQueFaltanYIgnoraLasPasadas() {
        MateriaDato materia = new MateriaDato(ALGEBRA, "Algebra", List.of(),
            List.of(LocalDate.of(2026, 10, 30), LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 10)));
        Resultado r = CalculadorProgreso.calcular(AHORA, PARAMETROS, List.of(actividad(3, EstadoActividad.CUMPLIDA)), List.of(), List.of(materia));

        assertThat(r.materias().get(0).proximaEvaluacion()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(r.materias().get(0).diasParaEvaluacion()).isEqualTo(6);
    }

    @Test
    void laEvaluacionDeHoyFaltaCeroDias() {
        MateriaDato materia = new MateriaDato(ALGEBRA, "Algebra", List.of(), List.of(LocalDate.of(2026, 11, 4)));
        Resultado r = CalculadorProgreso.calcular(AHORA, PARAMETROS, List.of(actividad(3, EstadoActividad.CUMPLIDA)), List.of(), List.of(materia));

        assertThat(r.materias().get(0).diasParaEvaluacion()).isZero();
    }

    @Test
    void unaMateriaSinActividadesEnElPlanNoAparece() {
        Resultado r = calcular(List.of(actividad(ALGEBRA, 3, EstadoActividad.CUMPLIDA, TipoActividad.ESTUDIO, 60)), List.of());

        assertThat(r.materias()).extracting(CalculadorProgreso.ProgresoMateria::materiaId).containsExactly(ALGEBRA);
    }

    // ---- Por semana ----

    @Test
    void laSerieSemanalAgrupaDeLunesADomingoYRellenaLasSemanasVacias() {
        // Semana del 19/10 (lunes): actividad del jueves 22. Semana del 26/10: nada. Semana del 2/11: lunes 2 y martes 3.
        Actividad s1 = new Actividad(500, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.CUMPLIDA,
            LocalDateTime.of(2026, 10, 22, 10, 0), LocalDateTime.of(2026, 10, 22, 11, 0), LocalDateTime.of(2026, 10, 22, 11, 0), null);
        Actividad s3a = actividad(2, EstadoActividad.CUMPLIDA);
        Actividad s3b = actividad(3, EstadoActividad.NO_CUMPLIDA);
        Resultado r = calcular(List.of(s1, s3a, s3b), List.of(new Sesion(500, 50), new Sesion(s3a.id(), 60)));

        assertThat(r.semanas()).hasSize(3);
        assertThat(r.semanas().get(0).semana()).isEqualTo(LocalDate.of(2026, 10, 19));
        assertThat(r.semanas().get(0).minutosPlanificados()).isEqualTo(60);
        assertThat(r.semanas().get(0).minutosRealizados()).isEqualTo(50);
        assertThat(r.semanas().get(1).semana()).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(r.semanas().get(1).minutosPlanificados()).isZero();
        assertThat(r.semanas().get(2).semana()).isEqualTo(LocalDate.of(2026, 11, 2));
        assertThat(r.semanas().get(2).minutosPlanificados()).isEqualTo(120);
        assertThat(r.semanas().get(2).minutosRealizados()).isEqualTo(60);
    }

    @Test
    void laSerieSemanalNoIncluyeReprogramadasNiFuturas() {
        Resultado r = calcular(List.of(actividad(2, EstadoActividad.REPROGRAMADA), actividad(9, EstadoActividad.PENDIENTE)), List.of());

        assertThat(r.semanas()).isEmpty();
    }

    // ---- Actividad reciente y marca "Nueva" ----

    @Test
    void laActividadRecienteVaPorFechaDeEstadoDescendenteConTope() {
        List<Actividad> muchas = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            LocalDateTime fin = LocalDateTime.of(2026, 10, 20, 10, 0).plusDays(i);
            muchas.add(new Actividad(100 + i, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.CUMPLIDA,
                fin.minusHours(1), fin, fin, null));
        }
        muchas.add(actividad(8, EstadoActividad.PENDIENTE)); // sin fecha de estado: no es "reciente"
        Resultado r = calcular(muchas, List.of());

        assertThat(r.recientes()).hasSize(10);
        assertThat(r.recientes().get(0).id()).isEqualTo(111);
        assertThat(r.recientes().get(9).id()).isEqualTo(102);
    }

    @Test
    void laActividadRecienteSoloTraeCumplidasYNoCumplidas() {
        // Las reprogramadas ya estan resumidas en el historial de replanificaciones: no van en la lista,
        // aunque su fecha de estado sea la mas nueva (una replanificacion deja varias juntas).
        LocalDateTime ayer = LocalDateTime.of(2026, 11, 3, 11, 0);
        LocalDateTime hoy = LocalDateTime.of(2026, 11, 4, 9, 0);
        Actividad cumplida = new Actividad(1, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.CUMPLIDA, ayer.minusHours(1), ayer, ayer, null);
        Actividad noCumplida = new Actividad(2, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.NO_CUMPLIDA, ayer.minusHours(3), ayer.minusHours(2), ayer.minusHours(2), null);
        Actividad reprogramada = new Actividad(3, ALGEBRA, "U", TipoActividad.ESTUDIO, EstadoActividad.REPROGRAMADA, ayer.plusDays(2), ayer.plusDays(2).plusHours(1), hoy, null);
        Resultado r = calcular(List.of(cumplida, noCumplida, reprogramada), List.of());

        assertThat(r.recientes()).extracting(CalculadorProgreso.ActividadReciente::id).containsExactly(1, 2);
        // ...pero siguen en el contador de reprogramadas
        assertThat(r.contadores().reprogramadas().estudio()).isEqualTo(1);
    }

    @Test
    void laActividadQueNacioEnUnaReplanificacionLlevaSuId() {
        LocalDateTime fin = LocalDateTime.of(2026, 11, 3, 11, 0);
        Actividad nueva = new Actividad(7, ALGEBRA, "Limites", TipoActividad.ESTUDIO, EstadoActividad.CUMPLIDA,
            fin.minusHours(1), fin, fin, 42);
        Resultado r = calcular(List.of(nueva), List.of());

        assertThat(r.recientes().get(0).replanificacionId()).isEqualTo(42);
        assertThat(r.recientes().get(0).unidadNombre()).isEqualTo("Limites");
        assertThat(r.recientes().get(0).materiaNombre()).isEqualTo("Algebra");
    }

    // ---- Determinismo ----

    @Test
    void mismasEntradasMismoResultado() {
        Actividad a = actividad(3, EstadoActividad.CUMPLIDA);
        List<Sesion> sesiones = List.of(new Sesion(a.id(), 40), new Sesion(null, 5));

        assertThat(calcular(List.of(a), sesiones)).isEqualTo(calcular(List.of(a), sesiones));
    }
}
