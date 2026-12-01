package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.ResultadoMotor.EstadoViabilidad;
import com.saap.planificacion.motor.ResultadoMotor.InformeObjetivo;
import com.saap.planificacion.motor.ResultadoMotor.MetaSemanal;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import com.saap.planificacion.motor.ResultadoMotor.Sobrecarga;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Plan APRENDIZAJE (CU-03). Clase pura, sin Spring ni base de datos.
//
// No apunta a un examen sino a avanzar de forma pareja durante un periodo
// (fechaInicio a fechaFin). Se arma semana por semana:
//   1. Cada materia tiene un trabajo pendiente (suma de sus unidades, ya ajustado por
//      dificultad). La meta de la semana es la parte de ese pendiente que corresponde a
//      los dias de la semana sobre los dias que quedan del periodo. Si el tiempo de la
//      semana no alcanza, las metas se achican en proporcion y lo que falta se arrastra.
//   2. Cada materia se estudia 2 o 3 veces por semana, en dias distintos y separados, y
//      nunca mas de 3 materias el mismo dia. Las unidades se estudian en orden.
//   3. Cuando se termina de programar una unidad se agendan dos repasos cortos (tipo
//      REPASO) a los ~3 y ~10 dias, si caen dentro del periodo. Una unidad que ya se estudio
//      (por sesiones reales) tiene sus repasos contados desde su ultimo estudio: los ya hechos se
//      saltean y los que ya pasaron sin hacerse se agendan desde el primer dia del plan.
//   4. Se devuelven las metas de cada semana y el informe de viabilidad de cada materia.
// Una evaluacion que cae dentro del periodo no cambia el plan: solo se avisa.
class PlanificadorAprendizaje {

    private static final DateTimeFormatter DIA_MES = DateTimeFormatter.ofPattern("dd/MM");
    private static final int REDONDEO = 15;

    private final ConfiguracionMotor config;

    PlanificadorAprendizaje(ConfiguracionMotor config) {
        this.config = config;
    }

    ResultadoMotor planificar(EntradaMotor entrada, LocalDateTime inicio) {
        LocalDate desde = inicio.toLocalDate();
        LocalDate hasta = ultimoDia(entrada, desde);
        List<String> avisos = new ArrayList<>();
        List<MateriaPlan> materias = armarMaterias(entrada, desde, hasta, avisos);
        if (materias.isEmpty()) {
            return new ResultadoMotor(desde, desde, new ArrayList<>(entrada.sesionesFijas()), List.of(), List.of(), avisos, List.of());
        }

        Corrida corrida = new Corrida(entrada, inicio, hasta, materias);
        for (LocalDate lunes = Calendario.semanaDe(desde); !lunes.isAfter(hasta); lunes = lunes.plusWeeks(1)) {
            LocalDate primero = lunes.isBefore(desde) ? desde : lunes;
            LocalDate ultimo = lunes.plusDays(6).isAfter(hasta) ? hasta : lunes.plusDays(6);
            corrida.colocarRepasos(primero, ultimo);   // los que quedaron pendientes de semanas anteriores
            corrida.estudiarSemana(primero, ultimo);
            corrida.colocarRepasos(primero, ultimo);   // los que caen en la misma semana que la unidad
        }

        List<SesionPlanificada> sesiones = corrida.sesiones;
        sesiones.addAll(entrada.sesionesFijas()); // lo congelado sigue en el plan, tal cual
        sesiones.sort(Comparator.comparing(SesionPlanificada::inicio).thenComparing(SesionPlanificada::materiaId));
        List<InformeObjetivo> informe = informe(materias, corrida, desde, hasta);
        avisarSiElRitmoNoAlcanza(informe, avisos);
        return new ResultadoMotor(desde, hasta, sesiones, sobrecargas(materias), informe, avisos, metasSemanales(sesiones));
    }

    // ---- Preparacion ------------------------------------------------------

    // Sin fecha de fin se planifica el periodo por defecto; nunca mas lejos que el horizonte.
    private LocalDate ultimoDia(EntradaMotor entrada, LocalDate desde) {
        LocalDate fin = entrada.fechaFin() != null ? entrada.fechaFin() : desde.plusDays(config.periodoAprendizajeDias() - 1L);
        LocalDate tope = desde.plusDays(config.horizonteMaxDias());
        if (fin.isAfter(tope)) {
            fin = tope;
        }
        return fin.isBefore(desde) ? desde : fin;
    }

    private List<MateriaPlan> armarMaterias(EntradaMotor entrada, LocalDate desde, LocalDate hasta, List<String> avisos) {
        List<MateriaPlan> materias = new ArrayList<>();
        for (MateriaEntrada materia : entrada.materias()) {
            if (materia.unidades().isEmpty()) {
                avisos.add(materia.nombre() + ": no tiene unidades cargadas, queda fuera del plan.");
                continue;
            }
            List<Pozo> pozos = new ArrayList<>();
            List<RepasoInicial> repasosIniciales = new ArrayList<>();
            Map<Integer, String> nombres = new HashMap<>();
            double sumaProgreso = 0;
            for (UnidadEntrada unidad : materia.unidades()) {
                sumaProgreso += unidad.progreso();
                nombres.put(unidad.id(), unidad.nombre());
                // Lo que ya esta fijo (sesiones congeladas) se descuenta del estudio pendiente.
                int minutos = config.minutosPendientes(unidad, materia.dificultad())
                        - Calendario.minutosFijosDeUnidad(entrada, materia.id(), unidad.id(), TipoActividad.ESTUDIO);
                if (minutos > 0) {
                    pozos.add(new Pozo(unidad.id(), minutos));
                } else {
                    repasosIniciales.addAll(repasosDeUnaUnidadEstudiada(entrada, materia, unidad, desde, hasta));
                }
            }
            if (pozos.isEmpty() && repasosIniciales.isEmpty()) {
                boolean quedaCongelado = entrada.sesionesFijas().stream().anyMatch(s -> s.materiaId().equals(materia.id()));
                if (!quedaCongelado) {
                    avisos.add(materia.nombre() + ": no queda nada pendiente de estudiar.");
                }
                continue;
            }
            // Las evaluaciones dentro del periodo no cambian el plan: solo se avisa.
            for (EvaluacionEntrada evaluacion : materia.evaluaciones()) {
                if (!evaluacion.fecha().isBefore(desde) && !evaluacion.fecha().isAfter(hasta)) {
                    avisos.add(evaluacion.titulo() + " (" + materia.nombre() + ") es el " + evaluacion.fecha().format(DIA_MES)
                            + ", dentro del período del plan: este plan no se arma para ese examen. Si querés prepararlo, usá un plan por examen.");
                }
            }
            double progresoPromedio = sumaProgreso / materia.unidades().size();
            MateriaPlan plan = new MateriaPlan(materia, pozos, nombres, prioridad(materia, progresoPromedio));
            plan.repasosIniciales.addAll(repasosIniciales);
            materias.add(plan);
        }
        materias.sort(Comparator.comparing((MateriaPlan m) -> m.id));
        return materias;
    }

    // Repasos de una unidad que ya no tiene nada por estudiar pero si se estudio de verdad: se cuentan
    // desde su ultimo estudio real (o desde la ultima sesion fija, si lo que queda lo cubren las
    // sesiones congeladas): el primero a repaso-unidad-dias-1 dias y el segundo a repaso-unidad-dias-2.
    //  - Se saltean los que ya se hicieron (los cumplidos y los congelados).
    //  - El que cae despues del fin del periodo se descarta.
    //  - El que ya paso sin hacerse no se pierde: se agenda desde el primer dia del plan (atrasado);
    //    si el segundo tambien esta atrasado, va al dia siguiente del primero.
    // Una unidad que nunca se estudio (por ejemplo, con progreso 100 cargado a mano) no genera repasos.
    private List<RepasoInicial> repasosDeUnaUnidadEstudiada(EntradaMotor entrada, MateriaEntrada materia, UnidadEntrada unidad,
                                                             LocalDate desde, LocalDate hasta) {
        LocalDate estudiada = unidad.ultimoEstudio() == null ? null : unidad.ultimoEstudio().toLocalDate();
        int fijosDeRepaso = 0;
        for (SesionPlanificada fija : entrada.sesionesFijas()) {
            if (fija.materiaId().equals(materia.id()) && unidad.id().equals(fija.unidadId())) {
                if (fija.tipo() == TipoActividad.REPASO) {
                    fijosDeRepaso++;
                } else if (estudiada == null || fija.fin().toLocalDate().isAfter(estudiada)) {
                    estudiada = fija.fin().toLocalDate();
                }
            }
        }
        List<RepasoInicial> repasos = new ArrayList<>();
        if (estudiada == null) {
            return repasos;
        }
        int[] dias = {config.repasoUnidadDias1(), config.repasoUnidadDias2()};
        int[] minutos = {config.repasoMaxMinutos(), config.repasoMinMinutos()};
        int saltear = unidad.repasosHechos() + fijosDeRepaso;
        LocalDate anterior = null;
        for (int i = saltear; i < dias.length; i++) {
            LocalDate objetivo = estudiada.plusDays(dias[i]);
            if (objetivo.isAfter(hasta)) {
                continue;
            }
            boolean atrasado = objetivo.isBefore(desde);
            if (atrasado) {
                objetivo = desde;
            }
            if (anterior != null && !objetivo.isAfter(anterior)) {
                objetivo = anterior.plusDays(1);
                if (objetivo.isAfter(hasta)) {
                    continue;
                }
            }
            repasos.add(new RepasoInicial(unidad.id(), estudiada, objetivo, minutos[i], atrasado));
            anterior = objetivo;
        }
        return repasos;
    }

    // Prioridad de 1 a 5: mas alta para las materias dificiles y con menos avance.
    private int prioridad(MateriaEntrada materia, double progresoPromedio) {
        int dificultad = materia.dificultad() == null ? 3 : materia.dificultad();
        double puntaje = 0.5 * (dificultad / 5.0) + 0.5 * (1 - progresoPromedio / 100.0);
        return Math.max(1, Math.min(5, (int) Math.ceil(puntaje * 5)));
    }

    // ---- Resultado --------------------------------------------------------

    private List<Sobrecarga> sobrecargas(List<MateriaPlan> materias) {
        List<Sobrecarga> resultado = new ArrayList<>();
        for (MateriaPlan materia : materias) {
            if (materia.faltante() > 0) {
                resultado.add(new Sobrecarga(null, materia.nombre, materia.faltante()));
            }
        }
        return resultado;
    }

    // Por cada materia: lo que hay que estudiar en el periodo, el tiempo disponible (sin lo que
    // necesitan las materias anteriores de la lista) y lo que no entro.
    private List<InformeObjetivo> informe(List<MateriaPlan> materias, Corrida corrida, LocalDate desde, LocalDate hasta) {
        String periodo = "Período " + desde.format(DIA_MES) + " al " + hasta.format(DIA_MES);
        int capacidadTotal = corrida.capacidadDelPeriodo(desde, hasta);
        List<InformeObjetivo> informe = new ArrayList<>();
        int comprometido = 0;
        for (MateriaPlan materia : materias) {
            int disponibles = Math.max(0, capacidadTotal - comprometido);
            int faltante = materia.faltante();
            EstadoViabilidad estado;
            if (faltante > 0 || materia.totalMinutos > disponibles) {
                estado = EstadoViabilidad.SOBRECARGA;
            } else if (materia.totalMinutos > config.umbralAjustado() * disponibles) {
                estado = EstadoViabilidad.AJUSTADO;
            } else {
                estado = EstadoViabilidad.OK;
            }
            informe.add(new InformeObjetivo(materia.id, materia.nombre, null, periodo, hasta,
                    materia.totalMinutos, disponibles, faltante, estado));
            comprometido += materia.totalMinutos;
        }
        return informe;
    }

    // Si una materia queda con faltante pero el tiempo libre alcanzaba, el limite no es la disponibilidad sino
    // el ritmo maximo del plan (sesionesSemanaMax sesiones de sesionMaxMinutos por semana y materia): se avisa
    // para que el informe de SOBRECARGA no confunda (ver docs/algoritmo-planificador.md, seccion 6).
    private void avisarSiElRitmoNoAlcanza(List<InformeObjetivo> informe, List<String> avisos) {
        for (InformeObjetivo materia : informe) {
            if (materia.faltanteMinutos() > 0 && materia.minutosDisponibles() >= materia.minutosNecesarios()) {
                avisos.add(materia.materiaNombre() + ": aunque tenés tiempo libre, la fecha de fin no alcanza para las "
                        + formatoHoras(materia.minutosNecesarios()) + " pendientes con el ritmo máximo del plan por aprendizaje ("
                        + config.sesionesSemanaMax() + " sesiones de " + formatoHoras(config.sesionMaxMinutos())
                        + " por semana en cada materia): quedan " + formatoHoras(materia.faltanteMinutos())
                        + " afuera. Elegí una fecha de fin más lejana.");
            }
        }
    }

    // Minutos por semana y materia, y las unidades que se avanzan (las que tienen sesion de estudio).
    private List<MetaSemanal> metasSemanales(List<SesionPlanificada> sesiones) {
        Map<String, Integer> minutos = new LinkedHashMap<>();
        Map<String, Set<Integer>> unidades = new LinkedHashMap<>();
        Map<String, LocalDate> semanas = new HashMap<>();
        Map<String, Integer> materias = new HashMap<>();
        for (SesionPlanificada sesion : sesiones) {
            LocalDate semana = Calendario.semanaDe(sesion.inicio().toLocalDate());
            String clave = semana + "/" + sesion.materiaId();
            semanas.put(clave, semana);
            materias.put(clave, sesion.materiaId());
            minutos.merge(clave, (int) new Intervalo(sesion.inicio(), sesion.fin()).minutos(), Integer::sum);
            unidades.computeIfAbsent(clave, k -> new LinkedHashSet<>());
            if (sesion.tipo() == TipoActividad.ESTUDIO && sesion.unidadId() != null) {
                unidades.get(clave).add(sesion.unidadId());
            }
        }
        List<MetaSemanal> metas = new ArrayList<>();
        minutos.forEach((clave, total) ->
                metas.add(new MetaSemanal(semanas.get(clave), materias.get(clave), total, new ArrayList<>(unidades.get(clave)))));
        metas.sort(Comparator.comparing(MetaSemanal::semana).thenComparing(MetaSemanal::materiaId));
        return metas;
    }

    // ---- Estructuras internas ---------------------------------------------

    // Una materia del plan con lo que falta estudiar de cada unidad (en orden).
    private static class MateriaPlan {
        final Integer id;
        final String nombre;
        final int prioridad;
        final List<Pozo> pozos;
        final Map<Integer, String> nombresDeUnidades;
        final int totalMinutos;
        final List<RepasoInicial> repasosIniciales = new ArrayList<>(); // de unidades que ya se estudiaron

        MateriaPlan(MateriaEntrada materia, List<Pozo> pozos, Map<Integer, String> nombres, int prioridad) {
            this.id = materia.id();
            this.nombre = materia.nombre();
            this.prioridad = prioridad;
            this.pozos = pozos;
            this.nombresDeUnidades = nombres;
            this.totalMinutos = pozos.stream().mapToInt(p -> p.minutos).sum();
        }

        int faltante() {
            return pozos.stream().mapToInt(p -> p.minutos).sum();
        }
    }

    // Un repaso de una unidad ya estudiada, calculado antes de empezar a repartir.
    private record RepasoInicial(Integer unidadId, LocalDate estudiada, LocalDate objetivo, int minutos, boolean atrasado) {
    }

    // Un repaso corto que hay que ubicar cerca de la fecha objetivo.
    private static class Repaso {
        final MateriaPlan materia;
        final Integer unidadId;
        final LocalDate estudiada;   // dia en que se termino de programar la unidad
        final LocalDate objetivo;    // dia ideal para repasarla
        final int minutos;
        final boolean atrasado;      // su fecha ya paso: si esta semana no hay lugar, pasa a la siguiente

        Repaso(MateriaPlan materia, Integer unidadId, LocalDate estudiada, LocalDate objetivo, int minutos) {
            this(materia, unidadId, estudiada, objetivo, minutos, false);
        }

        Repaso(MateriaPlan materia, Integer unidadId, LocalDate estudiada, LocalDate objetivo, int minutos, boolean atrasado) {
            this.materia = materia;
            this.unidadId = unidadId;
            this.estudiada = estudiada;
            this.objetivo = objetivo;
            this.minutos = minutos;
            this.atrasado = atrasado;
        }
    }

    // Estado de una corrida del algoritmo (se crea en cada llamada, asi el planificador no guarda estado).
    private class Corrida {
        final EntradaMotor entrada;
        final LocalDate hasta;
        final List<MateriaPlan> materias;
        final Map<LocalDate, List<Intervalo>> libres;
        final Map<LocalDate, Integer> libreDelDia = new HashMap<>();   // minutos que todavia se pueden usar
        final Map<LocalDate, Integer> cargaDelDia = new HashMap<>();   // minutos ya asignados
        final Map<LocalDate, Set<Integer>> materiasDelDia = new HashMap<>();
        final Map<LocalDate, Integer> usadoEnLaSemana = new HashMap<>();
        final List<SesionPlanificada> sesiones = new ArrayList<>();
        final List<Repaso> repasos = new ArrayList<>();

        Corrida(EntradaMotor entrada, LocalDateTime inicio, LocalDate hasta, List<MateriaPlan> materias) {
            this.entrada = entrada;
            this.hasta = hasta;
            this.materias = materias;
            // Repasos de las unidades que ya se estudiaron: se agendan igual que los que salen de esta corrida.
            for (MateriaPlan materia : materias) {
                for (RepasoInicial r : materia.repasosIniciales) {
                    repasos.add(new Repaso(materia, r.unidadId(), r.estudiada(), r.objetivo(), r.minutos(), r.atrasado()));
                }
            }
            this.libres = Calendario.libresPorDia(entrada, inicio, hasta);
            libres.forEach((dia, huecos) -> libreDelDia.put(dia, Math.min(Calendario.minutosLibres(huecos), topeDiario(dia))));
            // Las sesiones fijas ya usan tiempo, semana y materias del dia.
            for (SesionPlanificada fija : entrada.sesionesFijas()) {
                LocalDate dia = fija.inicio().toLocalDate();
                int minutos = (int) new Intervalo(fija.inicio(), fija.fin()).minutos();
                cargaDelDia.merge(dia, minutos, Integer::sum);
                materiasDelDia.computeIfAbsent(dia, d -> new HashSet<>()).add(fija.materiaId());
                usadoEnLaSemana.merge(Calendario.semanaDe(dia), minutos, Integer::sum);
            }
        }

        // Tope diario del estudiante menos lo que ya ocupan las sesiones fijas de ese dia.
        private int topeDiario(LocalDate dia) {
            return entrada.minutosDiariosMax() != null
                    ? Math.max(0, entrada.minutosDiariosMax() - Calendario.minutosFijosDelDia(entrada, dia)) : Integer.MAX_VALUE;
        }

        int libre(LocalDate dia) {
            return libreDelDia.getOrDefault(dia, 0);
        }

        // Cuanto queda del tope semanal (sin tope: todo).
        int cupoSemanal(LocalDate dia) {
            if (entrada.minutosSemanalesMax() == null) {
                return Integer.MAX_VALUE;
            }
            return Math.max(0, entrada.minutosSemanalesMax() - usadoEnLaSemana.getOrDefault(Calendario.semanaDe(dia), 0));
        }

        int capacidadDelPeriodo(LocalDate desde, LocalDate hasta) {
            Map<LocalDate, Integer> porSemana = new HashMap<>();
            for (LocalDate dia = desde; !dia.isAfter(hasta); dia = dia.plusDays(1)) {
                int libre = Math.min(Calendario.minutosLibres(libresOriginales(dia)), topeDiario(dia));
                porSemana.merge(Calendario.semanaDe(dia), libre, Integer::sum);
            }
            Map<LocalDate, Integer> fijoPorSemana = Calendario.minutosFijosPorSemana(entrada);
            int total = 0;
            for (Map.Entry<LocalDate, Integer> semana : porSemana.entrySet()) {
                int tope = entrada.minutosSemanalesMax() != null
                        ? Math.max(0, entrada.minutosSemanalesMax() - fijoPorSemana.getOrDefault(semana.getKey(), 0)) : Integer.MAX_VALUE;
                total += Math.min(semana.getValue(), tope);
            }
            return total;
        }

        // Los huecos del dia tal como eran antes de ubicar sesiones.
        private List<Intervalo> libresOriginales(LocalDate dia) {
            List<Intervalo> originales = new ArrayList<>(libres.getOrDefault(dia, List.of()));
            for (SesionPlanificada s : sesiones) {
                if (s.inicio().toLocalDate().equals(dia)) {
                    originales.add(new Intervalo(s.inicio(), s.fin()));
                }
            }
            return originales;
        }

        // ---- Estudio de la semana -------------------------------------------

        void estudiarSemana(LocalDate primero, LocalDate ultimo) {
            List<LocalDate> dias = new ArrayList<>();
            int cupoDeLosDias = 0;
            for (LocalDate dia = primero; !dia.isAfter(ultimo); dia = dia.plusDays(1)) {
                dias.add(dia);
                cupoDeLosDias += libre(dia);
            }
            int disponible = Math.min(cupoDeLosDias, cupoSemanal(primero));
            long diasQueQuedan = ChronoUnit.DAYS.between(primero, hasta) + 1;

            // Meta de la semana de cada materia: su parte del pendiente, sin pasar de 3 sesiones de 2 horas.
            Map<MateriaPlan, Integer> metas = new LinkedHashMap<>();
            int suma = 0;
            for (MateriaPlan materia : materias) {
                int pendiente = materia.faltante();
                if (pendiente <= 0) {
                    continue;
                }
                double parte = pendiente * (dias.size() / (double) diasQueQuedan);
                int meta = Math.min(Math.min(pendiente, config.sesionesSemanaMax() * config.sesionMaxMinutos()),
                        redondearArriba(parte));
                metas.put(materia, meta);
                suma += meta;
            }
            if (suma > disponible && suma > 0) {
                for (Map.Entry<MateriaPlan, Integer> meta : metas.entrySet()) {
                    meta.setValue((int) (Math.floor(meta.getValue() * (disponible / (double) suma) / REDONDEO) * REDONDEO));
                }
            }

            List<Map.Entry<MateriaPlan, Integer>> ordenadas = new ArrayList<>(metas.entrySet());
            ordenadas.sort(Comparator.comparingInt((Map.Entry<MateriaPlan, Integer> e) -> -e.getValue())
                    .thenComparing(e -> e.getKey().id));
            for (Map.Entry<MateriaPlan, Integer> meta : ordenadas) {
                if (meta.getValue() >= config.sesionMinMinutos()) {
                    estudiarMateria(meta.getKey(), meta.getValue(), dias);
                }
            }
        }

        // Reparte la meta de la semana de una materia en 2 o 3 dias distintos.
        private void estudiarMateria(MateriaPlan materia, int meta, List<LocalDate> dias) {
            int veces = meta < 2 * config.sesionMinMinutos() ? 1
                    : Math.max(config.sesionesSemanaMin(),
                            Math.min(config.sesionesSemanaMax(), (int) Math.ceil(meta / (double) config.sesionMaxMinutos())));
            List<LocalDate> elegidos = elegirDias(materia, veces, dias);
            int restante = meta;
            for (int i = 0; i < elegidos.size() && restante >= config.sesionMinMinutos(); i++) {
                int paraHoy = Math.min(config.sesionMaxMinutos(), redondearArriba(restante / (double) (elegidos.size() - i)));
                restante -= estudiarEnDia(materia, elegidos.get(i), Math.max(paraHoy, config.sesionMinMinutos()), meta, elegidos.size());
            }
        }

        // Elige los dias de la semana para la materia: primero los menos cargados, separados entre si
        // (sin dias pegados mientras haya alternativa), con lugar y con menos de 3 materias.
        private List<LocalDate> elegirDias(MateriaPlan materia, int veces, List<LocalDate> dias) {
            List<LocalDate> candidatos = new ArrayList<>();
            for (LocalDate dia : dias) {
                boolean hayLugar = libre(dia) >= config.sesionMinMinutos();
                Set<Integer> delDia = materiasDelDia.getOrDefault(dia, Set.of());
                if (hayLugar && !delDia.contains(materia.id) && delDia.size() < config.maxMateriasPorDia()) {
                    candidatos.add(dia);
                }
            }
            candidatos.sort(Comparator.comparingInt((LocalDate d) -> cargaDelDia.getOrDefault(d, 0)).thenComparing(d -> d));

            List<LocalDate> elegidos = new ArrayList<>();
            for (boolean permitirPegados : new boolean[] {false, true}) {
                for (LocalDate dia : candidatos) {
                    if (elegidos.size() >= veces) {
                        break;
                    }
                    boolean pegado = elegidos.stream().anyMatch(e -> Math.abs(ChronoUnit.DAYS.between(e, dia)) == 1);
                    if (!elegidos.contains(dia) && (permitirPegados || !pegado)) {
                        elegidos.add(dia);
                    }
                }
            }
            elegidos.sort(Comparator.naturalOrder());
            return elegidos;
        }

        // Ubica hasta "minutos" de estudio de la materia en un dia; devuelve cuantos pudo ubicar.
        private int estudiarEnDia(MateriaPlan materia, LocalDate dia, int minutos, int metaSemanal, int sesionesDeLaSemana) {
            int tope = Math.min(Math.min(minutos, libre(dia)), cupoSemanal(dia));
            int colocados = 0;
            List<Intervalo> huecos = libres.get(dia);
            while (tope - colocados >= config.sesionMinMinutos() && !materia.pozos.isEmpty() && huecos != null) {
                Pozo pozo = materia.pozos.get(0);
                boolean colocada = false;
                for (int i = 0; i < huecos.size() && !colocada; i++) {
                    Intervalo hueco = huecos.get(i);
                    int largo = Calendario.largoDeSesion(config, pozo.minutos, tope - colocados, (int) hueco.minutos());
                    if (largo == 0) {
                        continue;
                    }
                    LocalDateTime fin = hueco.inicio().plusMinutes(largo);
                    sesiones.add(new SesionPlanificada(materia.id, pozo.unidadId, null, hueco.inicio(), fin, materia.prioridad,
                            TipoActividad.ESTUDIO, "Plan por aprendizaje: meta de la semana en " + materia.nombre + " de "
                            + formatoHoras(metaSemanal) + " en " + sesionesDeLaSemana + (sesionesDeLaSemana == 1 ? " día" : " días")));
                    if (fin.isBefore(hueco.fin())) {
                        huecos.set(i, new Intervalo(fin, hueco.fin()));
                    } else {
                        huecos.remove(i);
                    }
                    pozo.minutos -= largo;
                    colocados += largo;
                    colocada = true;
                    if (pozo.minutos <= 0) {
                        materia.pozos.remove(pozo);
                        programarRepasos(materia, pozo.unidadId, dia);
                    }
                }
                if (!colocada) {
                    break;
                }
            }
            if (colocados > 0) {
                registrarUso(dia, materia.id, colocados);
            }
            return colocados;
        }

        private void registrarUso(LocalDate dia, Integer materiaId, int minutos) {
            libreDelDia.merge(dia, -minutos, Integer::sum);
            cargaDelDia.merge(dia, minutos, Integer::sum);
            materiasDelDia.computeIfAbsent(dia, d -> new HashSet<>()).add(materiaId);
            usadoEnLaSemana.merge(Calendario.semanaDe(dia), minutos, Integer::sum);
        }

        // ---- Repasos cortos ---------------------------------------------------

        // Al terminar de programar una unidad se agendan sus repasos, si caen dentro del periodo.
        private void programarRepasos(MateriaPlan materia, Integer unidadId, LocalDate estudiada) {
            int[] dias = {config.repasoUnidadDias1(), config.repasoUnidadDias2()};
            int[] minutos = {config.repasoMaxMinutos(), config.repasoMinMinutos()};
            for (int i = 0; i < dias.length; i++) {
                LocalDate objetivo = estudiada.plusDays(dias[i]);
                if (!objetivo.isAfter(hasta)) {
                    repasos.add(new Repaso(materia, unidadId, estudiada, objetivo, minutos[i]));
                }
            }
        }

        // Ubica los repasos que vencen dentro de [primero, ultimo], en el dia objetivo o en uno
        // cercano con lugar. Si no encuentran lugar esa semana, se descartan (menos los atrasados, que pasan a la siguiente).
        void colocarRepasos(LocalDate primero, LocalDate ultimo) {
            int[] desvios = {0, 1, -1, 2, -2, 3};
            for (Repaso repaso : new ArrayList<>(repasos)) {
                if (repaso.objetivo.isAfter(ultimo)) {
                    continue;
                }
                repasos.remove(repaso);
                boolean ubicado = false;
                for (int desvio : desvios) {
                    LocalDate dia = repaso.objetivo.plusDays(desvio);
                    boolean enRango = !dia.isBefore(primero) && !dia.isAfter(ultimo) && dia.isAfter(repaso.estudiada);
                    if (enRango && ubicarRepaso(repaso, dia)) {
                        ubicado = true;
                        break;
                    }
                }
                // Un repaso atrasado no se pierde: si esta semana no hay lugar, se intenta la siguiente.
                if (!ubicado && repaso.atrasado && !ultimo.plusDays(1).isAfter(hasta)) {
                    repasos.add(new Repaso(repaso.materia, repaso.unidadId, repaso.estudiada, ultimo.plusDays(1), repaso.minutos, true));
                }
            }
        }

        private boolean ubicarRepaso(Repaso repaso, LocalDate dia) {
            Set<Integer> delDia = materiasDelDia.getOrDefault(dia, Set.of());
            boolean cabeLaMateria = delDia.contains(repaso.materia.id) || delDia.size() < config.maxMateriasPorDia();
            List<Intervalo> huecos = libres.get(dia);
            if (!cabeLaMateria || huecos == null || libre(dia) < repaso.minutos || cupoSemanal(dia) < repaso.minutos) {
                return false;
            }
            LocalDateTime inicio = Calendario.tomarHueco(huecos, repaso.minutos);
            if (inicio == null) {
                return false;
            }
            long pasados = ChronoUnit.DAYS.between(repaso.estudiada, dia);
            sesiones.add(new SesionPlanificada(repaso.materia.id, repaso.unidadId, null, inicio, inicio.plusMinutes(repaso.minutos),
                    repaso.materia.prioridad, TipoActividad.REPASO,
                    "Repaso corto de " + repaso.materia.nombresDeUnidades.get(repaso.unidadId) + ": pasaron " + pasados + " días desde que lo estudiaste"));
            registrarUso(dia, repaso.materia.id, repaso.minutos);
            return true;
        }
    }

    // ---- Utilidades ---------------------------------------------------------

    private int redondearArriba(double minutos) {
        return (int) (Math.ceil(minutos / REDONDEO) * REDONDEO);
    }

    // 150 -> "2 h 30 min"; 120 -> "2 h"; 45 -> "45 min".
    private String formatoHoras(int minutos) {
        int horas = minutos / 60;
        int resto = minutos % 60;
        if (horas == 0) {
            return resto + " min";
        }
        return resto == 0 ? horas + " h" : horas + " h " + resto + " min";
    }
}
