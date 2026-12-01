package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.BloqueEntrada;
import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.ResultadoMotor.EstadoViabilidad;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Escenarios del motor: plan POR_EXAMEN, plan por APRENDIZAJE y las piezas que comparten.
// Fecha de referencia: lunes 26/10/2026, 09:00.
// Una unidad de dificultad 3 sin progreso necesita 6 h x 1,1 = 396 min, redondeado a 420
// (con dificultad 1: 6 h x 0,8 = 288 -> 300; con dificultad 5: 6 h x 1,4 = 504 -> 510).
class MotorPlanificacionTest {

    private static final LocalDateTime LUNES_09 = LocalDateTime.of(2026, 10, 26, 9, 0);

    private final MotorPlanificacion motor = new MotorPlanificacion();

    // ---- helpers ----------------------------------------------------------

    // Bloque recurrente todos los dias de la semana en el horario dado.
    private List<BloqueEntrada> todosLosDias(int horaInicio, int horaFin) {
        List<BloqueEntrada> bloques = new ArrayList<>();
        for (int dia = 1; dia <= 7; dia++) {
            bloques.add(new BloqueEntrada(true, dia, null, LocalTime.of(horaInicio, 0), LocalTime.of(horaFin, 0), true));
        }
        return bloques;
    }

    private MateriaEntrada materia(int id, int dificultad, LocalDate fechaEvaluacion, Integer peso, UnidadEntrada... unidades) {
        return new MateriaEntrada(id, "Materia " + id, dificultad, List.of(unidades),
                List.of(new EvaluacionEntrada(id * 10, "Parcial " + id, fechaEvaluacion, peso)));
    }

    private UnidadEntrada unidad(int id, int progreso) {
        return new UnidadEntrada(id, "Unidad " + id, progreso, 0);
    }

    private EntradaMotor entrada(LocalDateTime ahora, TipoPlan tipo, List<MateriaEntrada> materias, List<BloqueEntrada> bloques) {
        return new EntradaMotor(ahora, tipo, materias, bloques);
    }

    private ResultadoMotor porExamen(List<MateriaEntrada> materias, List<BloqueEntrada> bloques) {
        return motor.planificar(entrada(LUNES_09, TipoPlan.POR_EXAMEN, materias, bloques));
    }

    private long minutos(SesionPlanificada sesion) {
        return Duration.between(sesion.inicio(), sesion.fin()).toMinutes();
    }

    private Set<LocalDate> diasUsados(ResultadoMotor resultado) {
        return resultado.sesiones().stream().map(s -> s.inicio().toLocalDate()).collect(Collectors.toSet());
    }

    private List<SesionPlanificada> delDia(ResultadoMotor resultado, LocalDate dia) {
        return resultado.sesiones().stream().filter(s -> s.inicio().toLocalDate().equals(dia)).toList();
    }

    private long minutosDeMateria(ResultadoMotor resultado, int materiaId) {
        return resultado.sesiones().stream().filter(s -> s.materiaId() == materiaId).mapToLong(this::minutos).sum();
    }

    // ---- escenarios generales ----------------------------------------------

    @Test
    void sinMateriasElPlanEstaVacio() {
        ResultadoMotor resultado = porExamen(List.of(), todosLosDias(18, 20));

        assertTrue(resultado.sesiones().isEmpty());
        assertFalse(resultado.haySobrecarga());
        assertTrue(resultado.informe().isEmpty());
    }

    @Test
    void unaUnidadSeUbicaEnLosBloquesAntesDeLaEvaluacion() {
        LocalDate evaluacion = LocalDate.of(2026, 11, 2);
        ResultadoMotor resultado = porExamen(List.of(materia(1, 3, evaluacion, null, unidad(1, 0))), todosLosDias(18, 20));

        assertEquals(420, resultado.totalMinutos());
        assertFalse(resultado.haySobrecarga());
        for (SesionPlanificada s : resultado.sesiones()) {
            // cada sesion cae dentro del bloque 18:00-20:00 y antes del dia de la evaluacion
            assertTrue(s.inicio().toLocalTime().compareTo(LocalTime.of(18, 0)) >= 0);
            assertTrue(s.fin().toLocalTime().compareTo(LocalTime.of(20, 0)) <= 0);
            assertTrue(s.fin().toLocalDate().isBefore(evaluacion));
        }
    }

    @Test
    void lasSesionesRespetanLosLimitesDeDuracionYNoSeSolapan() {
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 5, LocalDate.of(2026, 11, 10), 8, unidad(1, 0), unidad(2, 20)),
                        materia(2, 2, LocalDate.of(2026, 11, 6), 5, unidad(3, 0))),
                todosLosDias(17, 21));

        List<SesionPlanificada> ordenadas = resultado.sesiones().stream()
                .sorted(Comparator.comparing(SesionPlanificada::inicio)).toList();
        for (SesionPlanificada s : ordenadas) {
            assertTrue(minutos(s) <= 120, "sesion de mas de 120 minutos");
            assertTrue(minutos(s) >= 30, "sesion de menos de 30 minutos");
        }
        for (int i = 1; i < ordenadas.size(); i++) {
            assertFalse(ordenadas.get(i).inicio().isBefore(ordenadas.get(i - 1).fin()), "sesiones solapadas");
        }
    }

    @Test
    void unaExcepcionQueBloqueaUnDiaLoQuitaDelPlan() {
        LocalDate martes = LocalDate.of(2026, 10, 27);
        List<BloqueEntrada> bloques = todosLosDias(18, 20);
        bloques.add(new BloqueEntrada(false, null, martes, LocalTime.of(0, 0), LocalTime.of(23, 59), false));

        ResultadoMotor resultado = porExamen(List.of(materia(1, 3, LocalDate.of(2026, 11, 2), null, unidad(1, 0))), bloques);

        assertFalse(diasUsados(resultado).contains(martes));
        assertEquals(420, resultado.totalMinutos());
    }

    @Test
    void unaExcepcionQueAgregaTiempoSeUsa() {
        LocalDate sabado = LocalDate.of(2026, 10, 31);
        List<BloqueEntrada> bloques = List.of(
                new BloqueEntrada(false, null, sabado, LocalTime.of(10, 0), LocalTime.of(12, 0), true));

        ResultadoMotor resultado = porExamen(List.of(materia(1, 3, LocalDate.of(2026, 11, 2), null, unidad(1, 0))), bloques);

        assertEquals(Set.of(sabado), diasUsados(resultado));
        assertEquals(120, resultado.totalMinutos());
        assertEquals(300, resultado.sobrecargas().get(0).faltanteMinutos());
    }

    @Test
    void elProgresoReduceLasHorasNecesarias() {
        LocalDate evaluacion = LocalDate.of(2026, 11, 9);

        ResultadoMotor mitad = porExamen(List.of(materia(1, 3, evaluacion, null, unidad(1, 50))), todosLosDias(18, 20));
        ResultadoMotor completa = porExamen(List.of(materia(1, 3, evaluacion, null, unidad(1, 100))), todosLosDias(18, 20));

        assertEquals(210, mitad.totalMinutos()); // 420 x 0,5
        assertTrue(completa.sesiones().isEmpty());
        assertFalse(completa.avisos().isEmpty()); // se avisa que no queda nada pendiente
    }

    @Test
    void laDificultadAumentaLasHorasNecesarias() {
        LocalDate evaluacion = LocalDate.of(2026, 11, 20);

        int facil = porExamen(List.of(materia(1, 1, evaluacion, null, unidad(1, 0))), todosLosDias(18, 20)).totalMinutos();
        int medio = porExamen(List.of(materia(1, 3, evaluacion, null, unidad(1, 0))), todosLosDias(18, 20)).totalMinutos();
        int dificil = porExamen(List.of(materia(1, 5, evaluacion, null, unidad(1, 0))), todosLosDias(18, 20)).totalMinutos();

        assertEquals(300, facil);   // 6 h x 0,8
        assertEquals(420, medio);   // 6 h x 1,1
        assertEquals(510, dificil); // 6 h x 1,4
    }

    @Test
    void lasHorasEstimadasDeLaUnidadReemplazanALasHorasBase() {
        UnidadEntrada conEstimacion = new UnidadEntrada(1, "Unidad 1", 0, 0, 3.0);
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 11, 20), null, conEstimacion)), todosLosDias(18, 20));

        assertEquals(210, resultado.totalMinutos()); // 3 h x 1,1 = 198 -> 210
    }

    @Test
    void alReplanificarSeDescuentaLoCumplidoYNoSePlanificaElPasado() {
        // Miercoles 28 a las 10:00. Ya se cumplieron 120 de los 420 minutos de la unidad.
        LocalDateTime miercoles10 = LocalDateTime.of(2026, 10, 28, 10, 0);
        UnidadEntrada conAvance = new UnidadEntrada(1, "Unidad 1", 0, 120);
        List<BloqueEntrada> bloques = new ArrayList<>(todosLosDias(18, 20));
        bloques.add(new BloqueEntrada(true, 3, null, LocalTime.of(9, 0), LocalTime.of(12, 0), true));

        ResultadoMotor resultado = motor.planificar(entrada(miercoles10, TipoPlan.POR_EXAMEN,
                List.of(materia(1, 3, LocalDate.of(2026, 11, 5), null, conAvance)), bloques));

        assertEquals(300, resultado.totalMinutos());
        for (SesionPlanificada s : resultado.sesiones()) {
            assertFalse(s.inicio().isBefore(miercoles10));
        }
        // el bloque 9-12 del miercoles se recorta a 10-12
        assertEquals(miercoles10, resultado.sesiones().get(0).inicio());
    }

    @Test
    void unaMateriaSinEvaluacionFuturaQuedaAfueraYSeAvisa() {
        MateriaEntrada vencida = materia(1, 3, LocalDate.of(2026, 10, 20), null, unidad(1, 0));
        ResultadoMotor resultado = porExamen(List.of(vencida), todosLosDias(18, 20));

        assertTrue(resultado.sesiones().isEmpty());
        assertEquals(1, resultado.avisos().size());
        assertTrue(resultado.avisos().get(0).contains("Materia 1"));
    }

    @Test
    void unaMateriaSinUnidadesQuedaAfueraYSeAvisa() {
        MateriaEntrada sinUnidades = materia(1, 3, LocalDate.of(2026, 11, 9), null);
        ResultadoMotor resultado = porExamen(List.of(sinUnidades), todosLosDias(18, 20));

        assertTrue(resultado.sesiones().isEmpty());
        assertTrue(resultado.avisos().get(0).contains("sin unidades") || resultado.avisos().get(0).contains("no tiene unidades"));
    }

    @Test
    void sinHoraDeInicioMasTardeElPlanArrancaAhoraYConFechaDeInicioArrancaDespues() {
        MateriaEntrada m = materia(1, 3, LocalDate.of(2026, 11, 20), null, unidad(1, 0));
        EntradaMotor desdeElJueves = new EntradaMotor(LUNES_09, TipoPlan.POR_EXAMEN, LocalDate.of(2026, 10, 29), null,
                null, null, List.of(m), todosLosDias(18, 20));

        ResultadoMotor resultado = motor.planificar(desdeElJueves);

        assertTrue(resultado.sesiones().stream().allMatch(s -> !s.inicio().toLocalDate().isBefore(LocalDate.of(2026, 10, 29))));
    }

    // ---- POR_EXAMEN: reparto dia por dia ------------------------------------

    // Tres materias con examenes en fechas distintas: ninguna se estudia entera antes que las otras.
    private List<MateriaEntrada> tresMaterias() {
        return List.of(
                materia(1, 3, LocalDate.of(2026, 11, 6), 8, unidad(11, 0), unidad(12, 0)),   // viernes 6/11
                materia(2, 3, LocalDate.of(2026, 11, 10), 8, unidad(21, 0), unidad(22, 0)),  // martes 10/11
                materia(3, 3, LocalDate.of(2026, 11, 13), 8, unidad(31, 0), unidad(32, 0))); // viernes 13/11
    }

    @Test
    void conTresExamenesNingunaMateriaSeAsignaEnteraAntesQueLaSiguiente() {
        ResultadoMotor resultado = porExamen(tresMaterias(), todosLosDias(15, 21));

        // en los primeros dias de la semana ya aparecen las tres materias
        Set<Integer> materiasEnLaPrimeraSemana = resultado.sesiones().stream()
                .filter(s -> s.inicio().toLocalDate().isBefore(LocalDate.of(2026, 10, 30)))
                .map(SesionPlanificada::materiaId).collect(Collectors.toSet());
        assertEquals(Set.of(1, 2, 3), materiasEnLaPrimeraSemana);
        assertFalse(resultado.haySobrecarga());
        // la materia del examen mas lejano tambien se trabaja desde el principio, no solo al final
        assertTrue(delDia(resultado, LocalDate.of(2026, 10, 26)).stream().anyMatch(s -> s.materiaId() == 3));
    }

    @Test
    void nuncaSeEstudianMasDeTresMateriasElMismoDia() {
        List<MateriaEntrada> cinco = new ArrayList<>();
        for (int id = 1; id <= 5; id++) {
            cinco.add(materia(id, 3, LocalDate.of(2026, 11, 8 + id), 5, unidad(id * 10, 0)));
        }
        ResultadoMotor resultado = porExamen(cinco, todosLosDias(15, 22));

        Map<LocalDate, Long> materiasPorDia = resultado.sesiones().stream().collect(
                Collectors.groupingBy(s -> s.inicio().toLocalDate(), Collectors.mapping(SesionPlanificada::materiaId, Collectors.toSet()))
        ).entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> (long) e.getValue().size()));
        assertTrue(materiasPorDia.values().stream().allMatch(n -> n <= 3), materiasPorDia.toString());
        assertEquals(5, resultado.sesiones().stream().map(SesionPlanificada::materiaId).distinct().count());
    }

    @Test
    void losDosUltimosDiasAntesDelExamenSonSoloDeRepasoDeEsaMateria() {
        ResultadoMotor resultado = porExamen(tresMaterias(), todosLosDias(15, 21));

        Map<Integer, LocalDate> examenes = Map.of(1, LocalDate.of(2026, 11, 6), 2, LocalDate.of(2026, 11, 10), 3, LocalDate.of(2026, 11, 13));
        examenes.forEach((materiaId, examen) -> {
            for (int atras = 1; atras <= 2; atras++) {
                List<SesionPlanificada> deEsaMateria = delDia(resultado, examen.minusDays(atras)).stream()
                        .filter(s -> s.materiaId() == materiaId).toList();
                assertFalse(deEsaMateria.isEmpty(), "sin repaso de la materia " + materiaId + " a " + atras + " dia(s) del examen");
                assertTrue(deEsaMateria.stream().allMatch(s -> s.tipo() == TipoActividad.REPASO), "la materia " + materiaId + " estudia en vez de repasar");
            }
            // y antes del repaso solo hay estudio
            assertTrue(resultado.sesiones().stream()
                    .filter(s -> s.materiaId() == materiaId && s.inicio().toLocalDate().isBefore(examen.minusDays(2)))
                    .allMatch(s -> s.tipo() == TipoActividad.ESTUDIO));
        });
    }

    @Test
    void elRepasoEsAproximadamenteElVeintePorCientoDelTrabajo() {
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 11, 12), null, unidad(1, 0), unidad(2, 0))), todosLosDias(15, 21));

        long repaso = resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.REPASO).mapToLong(this::minutos).sum();
        assertEquals(840, resultado.totalMinutos());
        assertEquals(180, repaso); // 2 unidades x 90 min (20 % de 420 = 84, redondeado a 30)
    }

    @Test
    void lasUnidadesSeEstudianEnOrdenYLasCompletasSeIgnoran() {
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 11, 12), null, unidad(1, 100), unidad(2, 0), unidad(3, 0))),
                todosLosDias(15, 21));

        List<Integer> estudio = resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.ESTUDIO)
                .map(SesionPlanificada::unidadId).toList();
        assertFalse(estudio.contains(1));
        assertEquals(estudio.stream().sorted().toList(), estudio, "las unidades no se estudian en orden");
    }

    @Test
    void cadaSesionTraeElMotivoYLaEvaluacionObjetivo() {
        ResultadoMotor resultado = porExamen(tresMaterias(), todosLosDias(15, 21));

        for (SesionPlanificada s : resultado.sesiones()) {
            assertEquals(s.materiaId() * 10, s.evaluacionId());
            assertTrue(s.motivo() != null && !s.motivo().isBlank());
            assertTrue(s.prioridad() >= 1 && s.prioridad() <= 5);
        }
        SesionPlanificada primera = resultado.sesiones().get(0);
        assertTrue(primera.motivo().contains("ritmo"), primera.motivo());
        SesionPlanificada repaso = resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.REPASO).findFirst().get();
        assertTrue(repaso.motivo().startsWith("Repaso final"), repaso.motivo());
    }

    @Test
    void elTopeDiarioYElSemanalLimitanElEstudio() {
        List<MateriaEntrada> materias = tresMaterias();
        EntradaMotor conTopeDiario = new EntradaMotor(LUNES_09, TipoPlan.POR_EXAMEN, null, null, 120, null, materias, todosLosDias(15, 21));
        ResultadoMotor diario = motor.planificar(conTopeDiario);
        for (LocalDate dia : diasUsados(diario)) {
            assertTrue(delDia(diario, dia).stream().mapToLong(this::minutos).sum() <= 120, "mas de 2 horas el " + dia);
        }

        EntradaMotor conTopeSemanal = new EntradaMotor(LUNES_09, TipoPlan.POR_EXAMEN, null, null, null, 600, materias, todosLosDias(15, 21));
        ResultadoMotor semanal = motor.planificar(conTopeSemanal);
        long primeraSemana = semanal.sesiones().stream()
                .filter(s -> s.inicio().toLocalDate().isBefore(LocalDate.of(2026, 11, 2))).mapToLong(this::minutos).sum();
        assertTrue(primeraSemana <= 600, "la semana pasa de 10 horas: " + primeraSemana);
    }

    @Test
    void elPlanEsDeterminista() {
        ResultadoMotor uno = porExamen(tresMaterias(), todosLosDias(15, 21));
        ResultadoMotor otro = porExamen(tresMaterias(), todosLosDias(15, 21));

        assertEquals(uno, otro);
    }

    // ---- POR_EXAMEN: evaluacion elegida --------------------------------------

    @Test
    void sePuedeElegirOtraEvaluacionComoObjetivoDeLaMateria() {
        MateriaEntrada conDos = new MateriaEntrada(1, "Materia 1", 3, List.of(unidad(1, 0)),
                List.of(new EvaluacionEntrada(10, "Parcial", LocalDate.of(2026, 11, 3), 5),
                        new EvaluacionEntrada(11, "Final", LocalDate.of(2026, 11, 20), 9)), 11);

        ResultadoMotor resultado = porExamen(List.of(conDos), todosLosDias(18, 20));

        assertTrue(resultado.sesiones().stream().allMatch(s -> s.evaluacionId() == 11));
        assertEquals(LocalDate.of(2026, 11, 20), resultado.informe().get(0).fechaEvaluacion());
    }

    // ---- Informe de viabilidad -----------------------------------------------

    @Test
    void conTiempoDeSobraElInformeDiceOk() {
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 11, 20), null, unidad(1, 0))), todosLosDias(15, 21));

        assertEquals(EstadoViabilidad.OK, resultado.informe().get(0).estado());
        assertEquals(420, resultado.informe().get(0).minutosNecesarios());
        assertEquals(0, resultado.informe().get(0).faltanteMinutos());
    }

    @Test
    void siSeUsaCasiTodoElTiempoDisponibleElInformeDiceAjustado() {
        // Examen el viernes 30: 4 dias (lun a jue) x 2 h = 480 min disponibles; se necesitan 420 (87 %).
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 10, 30), null, unidad(1, 0))), todosLosDias(18, 20));

        assertEquals(480, resultado.informe().get(0).minutosDisponibles());
        assertEquals(EstadoViabilidad.AJUSTADO, resultado.informe().get(0).estado());
        assertFalse(resultado.haySobrecarga());
    }

    @Test
    void siNoAlcanzaElTiempoElInformeDiceSobrecargaConElFaltanteCorrecto() {
        // Examen el miercoles 28: solo lunes y martes, 2 h por dia = 240 min de 420.
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 10, 28), null, unidad(1, 0))), todosLosDias(18, 20));

        assertEquals(240, resultado.totalMinutos());
        assertTrue(resultado.haySobrecarga());
        assertEquals(180, resultado.sobrecargas().get(0).faltanteMinutos());
        assertEquals(10, resultado.sobrecargas().get(0).evaluacionId());
        assertEquals(EstadoViabilidad.SOBRECARGA, resultado.informe().get(0).estado());
        assertEquals(180, resultado.informe().get(0).faltanteMinutos());
        assertEquals(240, resultado.informe().get(0).minutosDisponibles());
    }

    @Test
    void conSobrecargaSePriorizaLaEvaluacionMasCercanaYDeMayorPeso() {
        // Dos examenes seguidos (miercoles 28 y jueves 29) y tiempo para menos de la mitad (360 min de 840):
        // el tiempo escaso se reparte a favor de la evaluacion mas cercana y de mayor peso.
        MateriaEntrada cercanaYPesada = materia(1, 3, LocalDate.of(2026, 10, 28), 10, unidad(1, 0));
        MateriaEntrada lejanaYLiviana = materia(2, 3, LocalDate.of(2026, 10, 29), 2, unidad(2, 0));

        ResultadoMotor resultado = porExamen(List.of(cercanaYPesada, lejanaYLiviana), todosLosDias(18, 20));

        assertTrue(resultado.haySobrecarga());
        assertTrue(resultado.informe().stream().allMatch(i -> i.estado() == EstadoViabilidad.SOBRECARGA));
        // el primer dia, que es el unico en que compiten por el tiempo, la cercana y pesada recibe mas
        LocalDate lunes = LocalDate.of(2026, 10, 26);
        long cercanaElLunes = delDia(resultado, lunes).stream().filter(s -> s.materiaId() == 1).mapToLong(this::minutos).sum();
        long lejanaElLunes = delDia(resultado, lunes).stream().filter(s -> s.materiaId() == 2).mapToLong(this::minutos).sum();
        assertTrue(cercanaElLunes > lejanaElLunes, "lunes: cercana " + cercanaElLunes + " y lejana " + lejanaElLunes);
        assertTrue(resultado.totalMinutos() >= 330, "se aprovecha casi todo el tiempo disponible (360 min)");
    }

    @Test
    void elInformeDescuentaLoQueNecesitanLasEvaluacionesAnteriores() {
        ResultadoMotor resultado = porExamen(
                List.of(materia(1, 3, LocalDate.of(2026, 11, 2), null, unidad(1, 0)),
                        materia(2, 3, LocalDate.of(2026, 11, 6), null, unidad(2, 0))),
                todosLosDias(18, 20));

        // hasta el 2/11 hay 7 dias x 120 = 840; hasta el 6/11, 11 dias x 120 = 1320, de los que 420 son de la primera materia
        assertEquals(420, resultado.informe().get(0).minutosNecesarios());
        assertEquals(7 * 120, resultado.informe().get(0).minutosDisponibles());
        assertEquals(11 * 120 - 420, resultado.informe().get(1).minutosDisponibles());
    }

    // ---- Plan por aprendizaje ------------------------------------------------

    private static final LocalDate FIN_4_SEMANAS = LocalDate.of(2026, 11, 22); // domingo

    private ResultadoMotor aprendizaje(List<MateriaEntrada> materias, LocalDate fin, List<BloqueEntrada> bloques) {
        return motor.planificar(new EntradaMotor(LUNES_09, TipoPlan.APRENDIZAJE, null, fin, null, null, materias, bloques));
    }

    // Materia sin evaluaciones, con la cantidad de unidades pedida (cada una de 420 min con dificultad 3).
    private MateriaEntrada materiaLibre(int id, int cantidadUnidades) {
        List<UnidadEntrada> unidades = new ArrayList<>();
        for (int i = 1; i <= cantidadUnidades; i++) {
            unidades.add(unidad(id * 10 + i, 0));
        }
        return new MateriaEntrada(id, "Materia " + id, 3, unidades, List.of());
    }

    private List<SesionPlanificada> deMateria(ResultadoMotor resultado, int materiaId, TipoActividad tipo) {
        return resultado.sesiones().stream().filter(s -> s.materiaId() == materiaId && s.tipo() == tipo).toList();
    }

    @Test
    void porAprendizajeCadaMateriaSeEstudiaDosOTresVecesPorSemanaEnDiasDistintos() {
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 2), materiaLibre(2, 2), materiaLibre(3, 2)),
                FIN_4_SEMANAS, todosLosDias(15, 21));

        for (int materia = 1; materia <= 3; materia++) {
            Map<LocalDate, List<SesionPlanificada>> porSemana = deMateria(resultado, materia, TipoActividad.ESTUDIO).stream()
                    .collect(Collectors.groupingBy(s -> Calendario.semanaDe(s.inicio().toLocalDate())));
            assertEquals(4, porSemana.size(), "materia " + materia + " no se estudia todas las semanas");
            for (List<SesionPlanificada> sesiones : porSemana.values()) {
                long dias = sesiones.stream().map(s -> s.inicio().toLocalDate()).distinct().count();
                assertTrue(dias >= 2 && dias <= 3, "materia " + materia + " se estudia " + dias + " dias en una semana");
                assertEquals(sesiones.size(), dias, "dos sesiones de estudio de la misma materia el mismo dia");
            }
        }
    }

    @Test
    void porAprendizajeNuncaHayMasDeTresMateriasPorDiaNiSesionesFueraDeLimite() {
        List<MateriaEntrada> cinco = new ArrayList<>();
        for (int id = 1; id <= 5; id++) {
            cinco.add(materiaLibre(id, 2));
        }
        ResultadoMotor resultado = aprendizaje(cinco, FIN_4_SEMANAS, todosLosDias(15, 21));

        Map<LocalDate, Set<Integer>> materiasPorDia = resultado.sesiones().stream().collect(Collectors.groupingBy(
                s -> s.inicio().toLocalDate(), Collectors.mapping(SesionPlanificada::materiaId, Collectors.toSet())));
        assertTrue(materiasPorDia.values().stream().allMatch(m -> m.size() <= 3), materiasPorDia.toString());
        for (SesionPlanificada s : resultado.sesiones()) {
            if (s.tipo() == TipoActividad.ESTUDIO) {
                assertTrue(minutos(s) >= 30 && minutos(s) <= 120, "estudio de " + minutos(s) + " min");
            } else {
                assertTrue(minutos(s) >= 20 && minutos(s) <= 30, "repaso de " + minutos(s) + " min");
            }
            assertTrue(s.inicio().toLocalTime().compareTo(LocalTime.of(15, 0)) >= 0);
            assertTrue(s.fin().toLocalTime().compareTo(LocalTime.of(21, 0)) <= 0);
        }
        List<SesionPlanificada> ordenadas = resultado.sesiones().stream().sorted(Comparator.comparing(SesionPlanificada::inicio)).toList();
        for (int i = 1; i < ordenadas.size(); i++) {
            assertFalse(ordenadas.get(i).inicio().isBefore(ordenadas.get(i - 1).fin()), "sesiones solapadas");
        }
    }

    @Test
    void porAprendizajeLasUnidadesSeEstudianEnOrdenYNadaPasaDeLaFechaDeFin() {
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 3)), FIN_4_SEMANAS, todosLosDias(15, 21));

        List<Integer> unidades = deMateria(resultado, 1, TipoActividad.ESTUDIO).stream().map(SesionPlanificada::unidadId).toList();
        assertEquals(unidades.stream().sorted().toList(), unidades);
        assertTrue(resultado.sesiones().stream().allMatch(s -> !s.inicio().toLocalDate().isAfter(FIN_4_SEMANAS)));
        assertEquals(FIN_4_SEMANAS, resultado.fechaFin());
        assertTrue(resultado.sesiones().stream().allMatch(s -> s.evaluacionId() == null)); // no apunta a ningun examen
    }

    @Test
    void porAprendizajeLosRepasosCortosCaenALos3YLos10DiasDeEstudiarLaUnidad() {
        // Cuatro unidades: la primera se termina temprano y le quedan los dos repasos dentro del periodo.
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 4)), LocalDate.of(2026, 12, 6), todosLosDias(15, 21));

        List<SesionPlanificada> estudioUnidad1 = deMateria(resultado, 1, TipoActividad.ESTUDIO).stream()
                .filter(s -> s.unidadId() == 11).toList();
        LocalDate terminada = estudioUnidad1.get(estudioUnidad1.size() - 1).inicio().toLocalDate();
        List<LocalDate> repasos = deMateria(resultado, 1, TipoActividad.REPASO).stream()
                .filter(s -> s.unidadId() == 11).map(s -> s.inicio().toLocalDate()).sorted().toList();

        assertEquals(2, repasos.size(), "repasos de la unidad 1: " + repasos);
        long primero = java.time.temporal.ChronoUnit.DAYS.between(terminada, repasos.get(0));
        long segundo = java.time.temporal.ChronoUnit.DAYS.between(terminada, repasos.get(1));
        assertTrue(primero >= 1 && primero <= 6, "primer repaso a " + primero + " dias");
        assertTrue(segundo >= 7 && segundo <= 13, "segundo repaso a " + segundo + " dias");
        assertTrue(resultado.sesiones().stream().filter(s -> s.tipo() == TipoActividad.REPASO)
                .allMatch(s -> s.motivo().startsWith("Repaso corto")));
    }

    @Test
    void porAprendizajeNoSeAgendanRepasosQueCaenDespuesDelPeriodo() {
        // Una sola unidad de 2 h: se termina recien al final del periodo y sus repasos no entran.
        MateriaEntrada chica = new MateriaEntrada(1, "Materia 1", 3,
                List.of(new UnidadEntrada(11, "Unidad 11", 0, 0, 2.0)), List.of());
        LocalDate fin = LocalDate.of(2026, 11, 8);
        ResultadoMotor resultado = aprendizaje(List.of(chica), fin, todosLosDias(15, 21));

        assertTrue(resultado.sesiones().stream().noneMatch(s -> s.inicio().toLocalDate().isAfter(fin)));
    }

    @Test
    void porAprendizajeDevuelveLasMetasSemanalesDeCadaMateria() {
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 2), materiaLibre(2, 2)), FIN_4_SEMANAS, todosLosDias(15, 21));

        assertFalse(resultado.metasSemanales().isEmpty());
        for (var meta : resultado.metasSemanales()) {
            long enLaSemana = resultado.sesiones().stream()
                    .filter(s -> s.materiaId().equals(meta.materiaId()) && Calendario.semanaDe(s.inicio().toLocalDate()).equals(meta.semana()))
                    .mapToLong(this::minutos).sum();
            assertEquals(enLaSemana, meta.minutos());
            assertEquals(Calendario.semanaDe(meta.semana()), meta.semana()); // la semana se identifica por su lunes
        }
        var primera = resultado.metasSemanales().stream().filter(m -> m.materiaId() == 1).findFirst().get();
        assertTrue(primera.unidadIds().contains(11));
    }

    @Test
    void porAprendizajeUnaEvaluacionDentroDelPeriodoSoloGeneraUnAviso() {
        MateriaEntrada sinExamen = materiaLibre(1, 2);
        MateriaEntrada conExamen = new MateriaEntrada(1, "Materia 1", 3, sinExamen.unidades(),
                List.of(new EvaluacionEntrada(10, "Parcial 1", LocalDate.of(2026, 11, 10), 8)));

        ResultadoMotor base = aprendizaje(List.of(sinExamen), FIN_4_SEMANAS, todosLosDias(15, 21));
        ResultadoMotor resultado = aprendizaje(List.of(conExamen), FIN_4_SEMANAS, todosLosDias(15, 21));

        assertEquals(base.sesiones(), resultado.sesiones()); // el examen no cambia el plan
        assertEquals(1, resultado.avisos().size());
        assertTrue(resultado.avisos().get(0).contains("Parcial 1") && resultado.avisos().get(0).contains("10/11"));
    }

    @Test
    void porAprendizajeSinFechaDeFinPlanificaElPeriodoPorDefecto() {
        ResultadoMotor resultado = motor.planificar(entrada(LUNES_09, TipoPlan.APRENDIZAJE, List.of(materiaLibre(1, 2)), todosLosDias(15, 21)));

        assertEquals(LUNES_09.toLocalDate().plusDays(27), resultado.fechaFin());
        assertFalse(resultado.sesiones().isEmpty());
    }

    @Test
    void porAprendizajeConPocoTiempoElInformeDiceSobrecargaYElFaltanteEsCorrecto() {
        // 3 unidades (1260 min) en 2 semanas: no alcanza con 2-3 sesiones por semana.
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 3)), LocalDate.of(2026, 11, 8), todosLosDias(18, 20));

        var informe = resultado.informe().get(0);
        assertEquals(EstadoViabilidad.SOBRECARGA, informe.estado());
        assertEquals(1260, informe.minutosNecesarios());
        long estudiado = deMateria(resultado, 1, TipoActividad.ESTUDIO).stream().mapToLong(this::minutos).sum();
        assertEquals(1260 - estudiado, informe.faltanteMinutos());
        assertTrue(informe.faltanteMinutos() > 0);
        assertEquals(informe.faltanteMinutos(), resultado.sobrecargas().get(0).faltanteMinutos());
    }

    // Hallado en la validacion del 2026-11-07 (CU03-N14): el informe decia SOBRECARGA con 110 horas libres
    // y no explicaba por que. El motivo es el ritmo maximo del plan por aprendizaje (3 sesiones de 2 horas
    // por semana y materia), no la falta de tiempo: ahora el plan lo avisa.
    @Test
    void porAprendizajeSiSobraTiempoPeroElRitmoSemanalNoAlcanzaElPlanAvisaElMotivo() {
        // 3 unidades (21 h) en 2 semanas con 28 h libres: el tope de 6 h por semana deja 9 h afuera.
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 3)), LocalDate.of(2026, 11, 8), todosLosDias(18, 20));

        var informe = resultado.informe().get(0);
        assertEquals(EstadoViabilidad.SOBRECARGA, informe.estado());
        assertTrue(informe.minutosDisponibles() >= informe.minutosNecesarios(), "el tiempo libre alcanza");
        assertEquals(1, resultado.avisos().size());
        String aviso = resultado.avisos().get(0);
        assertTrue(aviso.contains("Materia 1") && aviso.contains("ritmo") && aviso.contains("3 sesiones de 2 h"), aviso);
        assertTrue(aviso.contains("9 h"), aviso); // lo que quedo afuera
    }

    @Test
    void porAprendizajeSiFaltaTiempoLibreElPlanNoCulpaAlRitmoSemanal() {
        // Con 1 hora libre por dia, en 2 semanas hay 14 h para 21 h: el problema es el tiempo, no el ritmo.
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 3)), LocalDate.of(2026, 11, 8), todosLosDias(20, 21));

        assertEquals(EstadoViabilidad.SOBRECARGA, resultado.informe().get(0).estado());
        assertTrue(resultado.avisos().isEmpty(), resultado.avisos().toString());
    }

    @Test
    void porAprendizajeConHolguraElInformeDiceOk() {
        ResultadoMotor resultado = aprendizaje(List.of(materiaLibre(1, 1)), FIN_4_SEMANAS, todosLosDias(15, 21));

        assertEquals(EstadoViabilidad.OK, resultado.informe().get(0).estado());
        assertEquals(0, resultado.informe().get(0).faltanteMinutos());
    }

    @Test
    void porAprendizajeAlReplanificarSeDescuentaLoCumplido() {
        MateriaEntrada conAvance = new MateriaEntrada(1, "Materia 1", 3,
                List.of(new UnidadEntrada(11, "Unidad 11", 0, 180)), List.of()); // 420 - 180
        ResultadoMotor resultado = aprendizaje(List.of(conAvance), FIN_4_SEMANAS, todosLosDias(15, 21));

        assertEquals(240, deMateria(resultado, 1, TipoActividad.ESTUDIO).stream().mapToLong(this::minutos).sum());
    }

    @Test
    void porAprendizajeRespetaLosTopesDiarioYSemanal() {
        List<MateriaEntrada> materias = List.of(materiaLibre(1, 3), materiaLibre(2, 3), materiaLibre(3, 3));
        ResultadoMotor diario = motor.planificar(new EntradaMotor(LUNES_09, TipoPlan.APRENDIZAJE, null, FIN_4_SEMANAS, 90, null,
                materias, todosLosDias(15, 21)));
        for (LocalDate dia : diasUsados(diario)) {
            assertTrue(delDia(diario, dia).stream().mapToLong(this::minutos).sum() <= 90, "mas de 90 min el " + dia);
        }

        ResultadoMotor semanal = motor.planificar(new EntradaMotor(LUNES_09, TipoPlan.APRENDIZAJE, null, FIN_4_SEMANAS, null, 480,
                materias, todosLosDias(15, 21)));
        Map<LocalDate, Long> porSemana = semanal.sesiones().stream().collect(Collectors.groupingBy(
                s -> Calendario.semanaDe(s.inicio().toLocalDate()), Collectors.summingLong(this::minutos)));
        assertTrue(porSemana.values().stream().allMatch(m -> m <= 480), porSemana.toString());
    }

    @Test
    void porAprendizajeEsDeterminista() {
        List<MateriaEntrada> materias = List.of(materiaLibre(1, 2), materiaLibre(2, 3));

        assertEquals(aprendizaje(materias, FIN_4_SEMANAS, todosLosDias(15, 21)), aprendizaje(materias, FIN_4_SEMANAS, todosLosDias(15, 21)));
    }

    @Test
    void porAprendizajeEstudiaEnMenosDiasQuePorExamenCuandoElExamenEstaLejos() {
        // Misma materia: por examen se estudia un poco cada dia hasta el parcial; por aprendizaje solo 2-3 veces por semana.
        LocalDate evaluacion = LocalDate.of(2026, 11, 20);
        MateriaEntrada conParcial = materia(1, 3, evaluacion, null, unidad(11, 0), unidad(12, 0));

        ResultadoMotor examen = porExamen(List.of(conParcial), todosLosDias(15, 21));
        ResultadoMotor aprende = aprendizaje(List.of(conParcial), evaluacion, todosLosDias(15, 21));

        assertTrue(diasUsados(examen).size() > diasUsados(aprende).size());
    }

    // ---- Lo estudiado de verdad (Fase A) ------------------------------------

    @Test
    void loHechoEsElMayorEntreElProgresoYLosMinutosRealesYNoSuSuma() {
        ConfiguracionMotor config = ConfiguracionMotor.porDefecto();
        // 6 h x 1,1 = 396 min de total
        assertEquals(420, config.minutosPendientes(new UnidadEntrada(1, "U", 0, 0), 3));
        assertEquals(210, config.minutosPendientes(new UnidadEntrada(1, "U", 50, 0), 3));     // progreso: 198 hechos
        assertEquals(270, config.minutosPendientes(new UnidadEntrada(1, "U", 0, 150), 3));    // reales: 150 hechos
        assertEquals(210, config.minutosPendientes(new UnidadEntrada(1, "U", 50, 150), 3));   // gana el progreso (198 > 150)
        assertEquals(180, config.minutosPendientes(new UnidadEntrada(1, "U", 20, 220), 3));   // ganan los reales (220 > 79)
        assertEquals(0, config.minutosPendientes(new UnidadEntrada(1, "U", 0, 500), 3));
    }

    @Test
    void conMinutosRealesElMotorSigueSiendoDeterminista() {
        List<MateriaEntrada> materias = List.of(
                materia(1, 3, LocalDate.of(2026, 11, 6), 5, new UnidadEntrada(11, "Unidad 11", 10, 90), unidad(12, 0)),
                materia(2, 3, LocalDate.of(2026, 11, 9), 5, new UnidadEntrada(21, "Unidad 21", 0, 200)));
        ResultadoMotor a = porExamen(materias, todosLosDias(15, 21));
        ResultadoMotor b = porExamen(materias, todosLosDias(15, 21));

        assertEquals(a.sesiones(), b.sesiones());
        assertEquals(a.informe(), b.informe());
    }
}
