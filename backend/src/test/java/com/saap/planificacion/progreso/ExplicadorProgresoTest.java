package com.saap.planificacion.progreso;

import com.saap.planificacion.progreso.CalculadorProgreso.Contador;
import com.saap.planificacion.progreso.CalculadorProgreso.Contadores;
import com.saap.planificacion.progreso.CalculadorProgreso.EstadoGeneral;
import com.saap.planificacion.progreso.CalculadorProgreso.EstadoGeneral.Nivel;
import com.saap.planificacion.progreso.CalculadorProgreso.ProgresoMateria;
import com.saap.planificacion.progreso.CalculadorProgreso.Resultado;
import com.saap.planificacion.progreso.ExplicadorProgreso.Explicacion;
import com.saap.planificacion.progreso.ExplicadorProgreso.Viabilidad;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// El explicador es puro: recibe el progreso ya calculado y la viabilidad, y devuelve dos textos fijos
// (el motivo y el consejo). Sin IA, sin base y sin Spring.
class ExplicadorProgresoTest {

    private static final int ALGEBRA = 1;
    private static final int FISICA = 2;

    private Resultado resultado(Nivel nivel, Integer porcentaje, int planificado, int realizado, int noCumplidas,
                                List<ProgresoMateria> materias) {
        return new Resultado(new EstadoGeneral(nivel, porcentaje, planificado, realizado),
            new Contadores(new Contador(0, 0), new Contador(noCumplidas, 0), new Contador(0, 0), new Contador(0, 0)),
            materias, List.of(), List.of(), 0);
    }

    // Una materia con lo planificado y realizado hasta hoy y, opcionalmente, una evaluacion en N dias.
    private ProgresoMateria materia(int id, String nombre, int planificado, int realizado, Integer diasParaEvaluacion) {
        LocalDate fecha = diasParaEvaluacion == null ? null : LocalDate.of(2026, 11, 8).plusDays(diasParaEvaluacion);
        return new ProgresoMateria(id, nombre, planificado, realizado, planificado == 0 ? null : realizado * 100 / planificado,
            50, fecha, diasParaEvaluacion);
    }

    private Viabilidad viabilidad(int materiaId, String estado, int necesarios, int disponibles) {
        return new Viabilidad(materiaId, "Materia " + materiaId, estado, necesarios, disponibles, Math.max(0, necesarios - disponibles));
    }

    // ---- Sin actividades vencidas y al dia ----

    @Test
    void sinActividadesVencidasExplicaQueNoHayConQueCompararYAconsejaEmpezar() {
        Explicacion e = ExplicadorProgreso.explicar(resultado(Nivel.SIN_VENCIDAS, null, 0, 0, 0, List.of()), List.of());

        assertThat(e.motivo()).contains("Todavía no venció ninguna actividad");
        assertThat(e.consejo()).contains("primera sesión");
    }

    @Test
    void alDiaDiceCuantoCumplioYAconsejaSeguirAsi() {
        Resultado r = resultado(Nivel.AL_DIA, 95, 600, 570, 0, List.of(materia(ALGEBRA, "Algebra", 600, 570, null)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(ALGEBRA, "OK", 300, 900)));

        assertThat(e.motivo()).contains("95 %").contains("9 h 30 min de 10 h");
        assertThat(e.consejo()).contains("Seguí así");
    }

    @Test
    void alDiaConUnaEvaluacionCercanaLaMencionaEnElConsejo() {
        Resultado r = resultado(Nivel.AL_DIA, 100, 600, 600, 0, List.of(
            materia(ALGEBRA, "Algebra", 300, 300, 20), materia(FISICA, "Fisica", 300, 300, 3)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of());

        assertThat(e.consejo()).contains("Fisica").contains("en 3 días");
    }

    // ---- Atrasado: el motivo ----

    @Test
    void atrasadoNombraLaMateriaQueMasLeFaltaYCuantasSesionesNoCumplio() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 75, 800, 600, 3, List.of(
            materia(ALGEBRA, "Algebra", 400, 380, null), materia(FISICA, "Fisica", 400, 220, null)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of());

        assertThat(e.motivo()).contains("10 h", "13 h 20 min").contains("Fisica").contains("3 h")
            .contains("3 sesiones sin cumplir");
    }

    @Test
    void conUnaSolaSesionNoCumplidaElTextoVaEnSingular() {
        Resultado r = resultado(Nivel.ATRASADO, 50, 120, 60, 1, List.of(materia(ALGEBRA, "Algebra", 120, 60, null)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of());

        assertThat(e.motivo()).contains("1 sesión sin cumplir").doesNotContain("sesiones");
    }

    // ---- Atrasado: el consejo, por prioridad ----

    @Test
    void siElTiempoNoAlcanzaElConsejoPideAmpliarLaDisponibilidad() {
        Resultado r = resultado(Nivel.ATRASADO, 40, 600, 240, 4, List.of(materia(FISICA, "Fisica", 600, 240, 5)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(FISICA, "SOBRECARGA", 600, 420)));

        assertThat(e.consejo()).contains("Materia 2").contains("3 h").contains("disponibilidad").contains("replanificá");
    }

    @Test
    void conUnaEvaluacionCercanaYTiempoDeSobraDiceQueTodaviaLlegaYQueMateriaPriorizar() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 80, 990, 790, 3, List.of(
            materia(ALGEBRA, "Algebra", 135, 161, 15), materia(FISICA, "Fisica", 855, 629, 4)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(FISICA, "OK", 435, 825)));

        assertThat(e.consejo()).contains("Fisica").contains("en 4 días").contains("Todavía llegás")
            .contains("7 h 15 min").contains("13 h 45 min");
    }

    @Test
    void conUnaEvaluacionCercanaYTiempoJustoPideNoFaltarANingunaSesion() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 80, 500, 400, 1, List.of(materia(FISICA, "Fisica", 500, 400, 1)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(FISICA, "AJUSTADO", 540, 600)));

        assertThat(e.consejo()).contains("mañana").contains("justo").contains("ninguna sesión");
    }

    @Test
    void sinEvaluacionCercanaYConTiempoDeSobraAconsejaPonerseAlDia() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 75, 400, 300, 1, List.of(materia(ALGEBRA, "Algebra", 400, 300, 30)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(ALGEBRA, "OK", 300, 2000)));

        assertThat(e.consejo()).contains("tiempo de sobra").contains("estudio manual");
    }

    @Test
    void sinEvaluacionCercanaYConTiempoJustoAvisaQueVaJusto() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 75, 400, 300, 1, List.of(materia(ALGEBRA, "Algebra", 400, 300, 30)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(viabilidad(ALGEBRA, "AJUSTADO", 540, 600)));

        assertThat(e.consejo()).contains("justo").contains("asistente");
    }

    @Test
    void laSobrecargaTienePrioridadSobreLaEvaluacionCercana() {
        Resultado r = resultado(Nivel.ATRASADO, 40, 600, 240, 2, List.of(
            materia(ALGEBRA, "Algebra", 300, 100, 2), materia(FISICA, "Fisica", 300, 140, 40)));

        Explicacion e = ExplicadorProgreso.explicar(r, List.of(
            viabilidad(ALGEBRA, "OK", 100, 500), viabilidad(FISICA, "SOBRECARGA", 900, 300)));

        assertThat(e.consejo()).contains("Materia 2").contains("disponibilidad");
    }

    // ---- Plan que ya no esta vigente ----

    @Test
    void siElPlanYaNoEstaVigenteHayMotivoPeroNoConsejo() {
        Resultado r = resultado(Nivel.ATRASADO, 50, 120, 60, 1, List.of(materia(ALGEBRA, "Algebra", 120, 60, null)));

        Explicacion e = ExplicadorProgreso.explicar(r, null);

        assertThat(e.motivo()).isNotBlank();
        assertThat(e.consejo()).isNull();
    }

    @Test
    void esDeterministico() {
        Resultado r = resultado(Nivel.ALGO_ATRASADO, 75, 800, 600, 3, List.of(
            materia(ALGEBRA, "Algebra", 400, 380, 4), materia(FISICA, "Fisica", 400, 220, 4)));
        List<Viabilidad> v = List.of(viabilidad(ALGEBRA, "OK", 100, 500), viabilidad(FISICA, "OK", 100, 500));

        assertThat(ExplicadorProgreso.explicar(r, v)).isEqualTo(ExplicadorProgreso.explicar(r, v));
    }
}
