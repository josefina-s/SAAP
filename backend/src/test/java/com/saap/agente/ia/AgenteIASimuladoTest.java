package com.saap.agente.ia;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.planificacion.motor.TipoPlan;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// El asistente simulado (reglas, sin IA). "Hoy" es lunes 26/10/2026.
class AgenteIASimuladoTest {

    private final AgenteIASimulado agente = new AgenteIASimulado(new ObjectMapper(),
        Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC));

    private Interpretacion interpretar(String mensaje) {
        return agente.interpretar("{}", List.of(), mensaje);
    }

    @Test
    void entiendeQueSePideArmarUnPlan() {
        Interpretacion i = interpretar("Armame un plan para esta semana");

        assertThat(i.intencion()).isEqualTo(Intencion.GENERAR_PLAN);
        assertThat(i.tipoPlan()).isEqualTo(TipoPlan.POR_EXAMEN);
    }

    @Test
    void entiendeElPlanDeAprendizaje() {
        assertThat(interpretar("haceme un plan más parejo, sin apuro").tipoPlan()).isEqualTo(TipoPlan.APRENDIZAJE);
    }

    @Test
    void entiendeQueSePideReplanificar() {
        assertThat(interpretar("Reorganizá mi plan, se me complicó la semana").intencion()).isEqualTo(Intencion.REPLANIFICAR);
    }

    @Test
    void elMartesNoPuedoBloqueaElProximoMartes() {
        Interpretacion i = interpretar("el martes no puedo");

        assertThat(i.intencion()).isEqualTo(Intencion.BLOQUEAR_DIA);
        assertThat(i.fecha()).isEqualTo(LocalDate.of(2026, 10, 27));
        assertThat(i.horaInicio()).isNull(); // todo el dia
    }

    @Test
    void siHoyEsElMismoDiaDeLaSemanaSeTomaElDeLaSemanaQueViene() {
        assertThat(interpretar("el lunes no puedo").fecha()).isEqualTo(LocalDate.of(2026, 11, 2));
    }

    @Test
    void laTardeSeConvierteEnUnRangoDeHoras() {
        Interpretacion i = interpretar("el jueves a la tarde no puedo");

        assertThat(i.fecha()).isEqualTo(LocalDate.of(2026, 10, 29));
        assertThat(i.horaInicio()).isEqualTo(LocalTime.of(13, 0));
        assertThat(i.horaFin()).isEqualTo(LocalTime.of(20, 0));
    }

    @Test
    void entiendeMananaYHoyYFechasConBarra() {
        assertThat(interpretar("mañana no puedo").fecha()).isEqualTo(LocalDate.of(2026, 10, 27));
        assertThat(interpretar("hoy no voy a poder estudiar").fecha()).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(interpretar("el 30/10 no puedo").fecha()).isEqualTo(LocalDate.of(2026, 10, 30));
    }

    @Test
    void laMananaComoPartedelDiaNoSeConfundeConElDiaSiguiente() {
        Interpretacion i = interpretar("el miércoles a la mañana no puedo");

        assertThat(i.fecha()).isEqualTo(LocalDate.of(2026, 10, 28));
        assertThat(i.horaInicio()).isEqualTo(LocalTime.of(8, 0));
        assertThat(i.horaFin()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test
    void entiendeElTiempoExtraConSuRangoDeHoras() {
        Interpretacion i = interpretar("el sábado tengo libre de 10 a 14");

        assertThat(i.intencion()).isEqualTo(Intencion.AGREGAR_TIEMPO);
        assertThat(i.fecha()).isEqualTo(LocalDate.of(2026, 10, 31));
        assertThat(i.horaInicio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(i.horaFin()).isEqualTo(LocalTime.of(14, 0));
    }

    @Test
    void siFaltanLasHorasDelTiempoExtraPregunta() {
        Interpretacion i = interpretar("el sábado tengo libre");

        assertThat(i.intencion()).isEqualTo(Intencion.CONVERSAR);
        assertThat(i.respuesta()).contains("Entre qué horas");
    }

    @Test
    void resolverTareasYEjerciciosEsFueraDeAlcance() {
        assertThat(interpretar("resolvé este ejercicio de física").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("haceme la tarea de álgebra").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("demostrame este teorema").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
    }

    @Test
    void lasPreguntasSobreUnTemaSeBuscanEnElMaterial() {
        // el asistente simulado no explica: delega en la busqueda del material (RAG)
        assertThat(interpretar("Explicame cómo se resuelven las derivadas").intencion()).isEqualTo(Intencion.CONSULTAR_MATERIAL);
        assertThat(interpretar("resumí el apunte de la clase 4").intencion()).isEqualTo(Intencion.CONSULTAR_MATERIAL);
        assertThat(interpretar("qué es una integral").intencion()).isEqualTo(Intencion.CONSULTAR_MATERIAL);
        assertThat(interpretar("qué dice mi apunte sobre recursividad").intencion()).isEqualTo(Intencion.CONSULTAR_MATERIAL);
    }

    @Test
    void sinFragmentosNoRespondeNada() {
        RespuestaMaterial r = agente.responderConMaterial("que es una integral", List.of());

        assertThat(r.respondida()).isFalse();
    }

    @Test
    void conFragmentosRespondeConLoQueDiceElPrimeroYLoCita() {
        List<FragmentoMaterial> fragmentos = List.of(
            new FragmentoMaterial("Apunte A", "La integral es el area bajo la curva. " + "Mas texto. ".repeat(100)),
            new FragmentoMaterial("Apunte B", "Otro tema."));

        RespuestaMaterial r = agente.responderConMaterial("que es una integral", fragmentos);

        assertThat(r.respondida()).isTrue();
        assertThat(r.respuesta()).contains("Según tu material").contains("La integral es el area bajo la curva.");
        assertThat(r.respuesta().length()).isLessThan(600); // se recorta: no vuelca el fragmento entero
        assertThat(r.fuentes()).containsExactly(0);
    }

    @Test
    void loQueNoTieneNadaQueVerConLaPlanificacionEsFueraDeAlcance() {
        assertThat(interpretar("decime cuál es la receta de la pasta frola").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("escribime un código en python que ordene una lista").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("tengo dolor de cabeza, qué remedio me tomo").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("contame un chiste").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
        assertThat(interpretar("¿quién ganó el partido de ayer?").intencion()).isEqualTo(Intencion.FUERA_DE_ALCANCE);
    }

    @Test
    void laPalabraProgramaoDelPlanNoDisparaElRechazo() {
        // "programar" una sesion o hablar de la materia "Programacion" es planificar
        assertThat(interpretar("armame un plan para Programación II").intencion()).isEqualTo(Intencion.GENERAR_PLAN);
        assertThat(interpretar("cuándo es mi próximo parcial de Programación").intencion()).isEqualTo(Intencion.CONSULTAR);
    }

    @Test
    void mencionarEjerciciosAlPlanificarNoEsPedirContenido() {
        assertThat(interpretar("el martes no puedo estudiar porque tengo ejercicios del trabajo").intencion()).isEqualTo(Intencion.BLOQUEAR_DIA);
    }

    @Test
    void entiendeQueSePideUnResumen() {
        assertThat(interpretar("¿Cómo vengo?").intencion()).isEqualTo(Intencion.RESUMEN);
        assertThat(interpretar("hacé un resumen de mi evolución").intencion()).isEqualTo(Intencion.RESUMEN);
    }

    @Test
    void respondeLaProximaEvaluacionConLosDatosDelContexto() {
        String contexto = "{\"materias\":[{\"nombre\":\"Algebra\",\"evaluaciones\":["
            + "{\"titulo\":\"Final\",\"fecha\":\"2026-12-10\",\"diasRestantes\":45,\"nota\":null},"
            + "{\"titulo\":\"Parcial 1\",\"fecha\":\"2026-11-02\",\"diasRestantes\":7,\"nota\":null}]}]}";

        Interpretacion i = agente.interpretar(contexto, List.of(), "¿cuándo es mi próximo parcial?");

        assertThat(i.intencion()).isEqualTo(Intencion.CONSULTAR);
        assertThat(i.respuesta()).contains("Parcial 1").contains("Algebra").contains("7 días");
    }

    @Test
    void unSaludoSeResponde() {
        Interpretacion i = interpretar("hola");

        assertThat(i.intencion()).isEqualTo(Intencion.CONVERSAR);
        assertThat(i.respuesta()).contains("simulado");
    }

    @Test
    void elEstadoIndicaQueEsSimulado() {
        assertThat(agente.estado().proveedor()).isEqualTo("simulado");
        assertThat(agente.estado().disponible()).isTrue();
    }

    @Test
    void elResumenSeArmaConLasCifrasDeLasMetricas() {
        String datos = "{\"horas\":{\"minutosTotales\":150,\"sesiones\":4,\"diasConEstudio\":3},"
            + "\"cumplimiento\":{\"porcentaje\":80,\"noCumplidas\":1},\"notas\":{\"promedio\":7.5}}";

        String resumen = agente.redactarResumen(datos);

        assertThat(resumen).contains("2 h 30 min").contains("4 sesiones").contains("80%").contains("Logros:").contains("Recomendaciones:");
    }
}
