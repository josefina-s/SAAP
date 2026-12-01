package com.saap.planificacion.motor;

import com.saap.planificacion.motor.EntradaMotor.EvaluacionEntrada;
import com.saap.planificacion.motor.EntradaMotor.MateriaEntrada;
import com.saap.planificacion.motor.EntradaMotor.UnidadEntrada;
import com.saap.planificacion.motor.ResultadoMotor.EstadoViabilidad;
import com.saap.planificacion.motor.ResultadoMotor.InformeObjetivo;
import com.saap.planificacion.motor.ResultadoMotor.SesionPlanificada;
import com.saap.planificacion.motor.ResultadoMotor.Sobrecarga;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// Plan POR_EXAMEN (CU-03). Clase pura, sin Spring ni base de datos.
//
// Idea: cada evaluacion que hay que preparar es un "objetivo". En lugar de
// llenar los primeros bloques con una materia hasta terminarla, el estudio se
// reparte DIA POR DIA entre todos los objetivos activos, segun el "ritmo
// requerido" de cada uno (minutos pendientes / dias con tiempo que le quedan):
//
//   1. Para cada objetivo se calcula el trabajo pendiente: 80 % ESTUDIO y 20 %
//      REPASO. El repaso solo se hace en los ultimos dias antes del examen.
//   2. Cada dia se miran los minutos libres (con los topes del estudiante), se
//      eligen las materias de mayor ritmo (hasta el maximo por dia) y se les
//      reparte el tiempo en proporcion a su ritmo.
//   3. Cada reparto se convierte en sesiones de 30 a 120 minutos dentro de los
//      huecos libres del dia, sin superponerse.
//   4. Al final se arma el informe de viabilidad de cada evaluacion.
class PlanificadorPorExamen {

    // Etiqueta del ritmo en el motivo de cada sesion (minutos por dia).
    private static final int RITMO_ALTO_MINUTOS = 90;
    private static final int RITMO_MEDIO_MINUTOS = 45;

    private final ConfiguracionMotor config;

    PlanificadorPorExamen(ConfiguracionMotor config) {
        this.config = config;
    }

    ResultadoMotor planificar(EntradaMotor entrada, LocalDateTime inicio) {
        LocalDate hoy = inicio.toLocalDate();
        List<String> avisos = new ArrayList<>();
        List<Objetivo> objetivos = armarObjetivos(entrada, hoy, avisos);
        if (objetivos.isEmpty()) {
            return new ResultadoMotor(hoy, hoy, new ArrayList<>(entrada.sesionesFijas()), List.of(), List.of(), avisos, List.of());
        }

        // El ultimo dia de estudio es el anterior a la ultima evaluacion.
        LocalDate ultimoDia = objetivos.stream().map(o -> o.fecha.minusDays(1)).max(Comparator.naturalOrder()).get();
        Map<LocalDate, List<Intervalo>> libres = Calendario.libresPorDia(entrada, inicio, ultimoDia);
        Map<LocalDate, Integer> capacidad = capacidadPorDia(libres, entrada, hoy, ultimoDia);

        for (Objetivo objetivo : objetivos) {
            objetivo.prepararPozos(capacidad, config);
        }
        List<SesionPlanificada> sesiones = new ArrayList<>();
        repartirDiaPorDia(entrada, objetivos, libres, hoy, ultimoDia, sesiones);
        sesiones.addAll(entrada.sesionesFijas()); // lo congelado sigue en el plan, tal cual

        sesiones.sort(Comparator.comparing(SesionPlanificada::inicio).thenComparing(SesionPlanificada::materiaId));
        return new ResultadoMotor(hoy, ultimoDia, sesiones, sobrecargas(objetivos),
                informe(objetivos, capacidad, hoy), avisos, List.of());
    }

    // ---- Paso 1: objetivos ------------------------------------------------

    // Un objetivo por materia: la evaluacion elegida (o la proxima) y las unidades con trabajo pendiente.
    private List<Objetivo> armarObjetivos(EntradaMotor entrada, LocalDate hoy, List<String> avisos) {
        List<Objetivo> objetivos = new ArrayList<>();
        for (MateriaEntrada materia : entrada.materias()) {
            if (materia.unidades().isEmpty()) {
                avisos.add(materia.nombre() + ": no tiene unidades cargadas, queda fuera del plan.");
                continue;
            }
            EvaluacionEntrada evaluacion = evaluacionObjetivo(materia, hoy);
            if (evaluacion == null) {
                avisos.add(materia.nombre() + ": no tiene una evaluación futura, queda fuera del plan.");
                continue;
            }
            if (evaluacion.fecha().isAfter(hoy.plusDays(config.horizonteMaxDias() + 1L))) {
                avisos.add(materia.nombre() + ": " + evaluacion.titulo() + " está a más de "
                        + config.horizonteMaxDias() + " días, todavía no se planifica.");
                continue;
            }

            List<Pozo> unidades = new ArrayList<>();
            double sumaProgreso = 0;
            for (UnidadEntrada unidad : materia.unidades()) {
                sumaProgreso += unidad.progreso();
                int minutos = config.minutosPendientes(unidad, materia.dificultad());
                if (minutos > 0) {
                    unidades.add(new Pozo(unidad.id(), minutos));
                }
            }
            if (unidades.isEmpty()) {
                avisos.add(materia.nombre() + ": no queda nada pendiente para " + evaluacion.titulo() + ".");
                continue;
            }
            Map<Integer, Integer> fijoEstudio = new HashMap<>();
            Map<Integer, Integer> fijoRepaso = new HashMap<>();
            for (Pozo unidad : unidades) {
                fijoEstudio.put(unidad.unidadId, Calendario.minutosFijosDeUnidad(entrada, materia.id(), unidad.unidadId, TipoActividad.ESTUDIO));
                fijoRepaso.put(unidad.unidadId, Calendario.minutosFijosDeUnidad(entrada, materia.id(), unidad.unidadId, TipoActividad.REPASO));
            }
            objetivos.add(new Objetivo(materia, evaluacion, unidades,
                    prioridad(materia, evaluacion, sumaProgreso / materia.unidades().size(), hoy), fijoEstudio, fijoRepaso));
        }
        // Orden estable: evaluacion mas cercana primero (desempata por id).
        objetivos.sort(Comparator.comparing((Objetivo o) -> o.fecha).thenComparing(o -> o.evaluacionId));
        return objetivos;
    }

    // La evaluacion que eligio el estudiante o, si no eligio, la mas proxima. Tiene que ser
    // posterior a hoy: hace falta al menos un dia completo antes de ella.
    private EvaluacionEntrada evaluacionObjetivo(MateriaEntrada materia, LocalDate hoy) {
        if (materia.evaluacionObjetivoId() != null) {
            return materia.evaluaciones().stream()
                    .filter(e -> e.id().equals(materia.evaluacionObjetivoId()) && e.fecha().isAfter(hoy))
                    .findFirst().orElse(null);
        }
        return materia.evaluaciones().stream()
                .filter(e -> e.fecha().isAfter(hoy))
                .min(Comparator.comparing(EvaluacionEntrada::fecha))
                .orElse(null);
    }

    // Prioridad de 1 a 5 = mitad urgencia + mitad importancia (peso de la evaluacion,
    // dificultad y lo que falta de la materia).
    private int prioridad(MateriaEntrada materia, EvaluacionEntrada evaluacion, double progresoPromedio, LocalDate hoy) {
        long dias = ChronoUnit.DAYS.between(hoy, evaluacion.fecha());
        double urgencia = 1.0 / (1 + dias / 7.0);
        double peso = evaluacion.peso() == null ? 0.5 : Math.min(evaluacion.peso(), 10) / 10.0;
        int dificultad = materia.dificultad() == null ? 3 : materia.dificultad();
        double importancia = 0.4 * peso + 0.3 * (dificultad / 5.0) + 0.3 * (1 - progresoPromedio / 100.0);
        double puntaje = 0.5 * urgencia + 0.5 * importancia;
        return Math.max(1, Math.min(5, (int) Math.ceil(puntaje * 5)));
    }

    // ---- Tiempo libre -----------------------------------------------------

    // Minutos que se pueden estudiar cada dia: lo libre, con el tope diario y el semanal
    // (el semanal se va gastando desde el primer dia de la semana).
    private Map<LocalDate, Integer> capacidadPorDia(Map<LocalDate, List<Intervalo>> libres, EntradaMotor entrada,
                                                    LocalDate desde, LocalDate hasta) {
        Map<LocalDate, Integer> capacidad = new TreeMap<>();
        Map<LocalDate, Integer> usadoPorSemana = new HashMap<>(Calendario.minutosFijosPorSemana(entrada));
        for (LocalDate dia = desde; !dia.isAfter(hasta); dia = dia.plusDays(1)) {
            int libre = libres.getOrDefault(dia, List.of()).stream().mapToInt(i -> (int) i.minutos()).sum();
            int cupo = Math.min(libre, topeDelDia(entrada, dia, usadoPorSemana.getOrDefault(Calendario.semanaDe(dia), 0)));
            usadoPorSemana.merge(Calendario.semanaDe(dia), cupo, Integer::sum);
            capacidad.put(dia, cupo);
        }
        return capacidad;
    }

    // Los minutos de las sesiones fijas del dia ya estan usados: cuentan dentro del tope diario.
    private int topeDelDia(EntradaMotor entrada, LocalDate dia, int usadoEnLaSemana) {
        int tope = entrada.minutosDiariosMax() != null
                ? Math.max(0, entrada.minutosDiariosMax() - Calendario.minutosFijosDelDia(entrada, dia)) : Integer.MAX_VALUE;
        if (entrada.minutosSemanalesMax() != null) {
            tope = Math.min(tope, Math.max(0, entrada.minutosSemanalesMax() - usadoEnLaSemana));
        }
        return tope;
    }

    // ---- Pasos 2 y 3: reparto dia por dia ---------------------------------

    private void repartirDiaPorDia(EntradaMotor entrada, List<Objetivo> objetivos, Map<LocalDate, List<Intervalo>> libres,
                                   LocalDate desde, LocalDate hasta, List<SesionPlanificada> sesiones) {
        Map<LocalDate, Integer> usadoPorSemana = new HashMap<>(Calendario.minutosFijosPorSemana(entrada));
        for (LocalDate dia = desde; !dia.isAfter(hasta); dia = dia.plusDays(1)) {
            List<Intervalo> huecos = libres.get(dia);
            if (huecos == null) {
                continue;
            }
            int libre = huecos.stream().mapToInt(i -> (int) i.minutos()).sum();
            int cupoDelDia = Math.min(libre, topeDelDia(entrada, dia, usadoPorSemana.getOrDefault(Calendario.semanaDe(dia), 0)));
            if (cupoDelDia < config.sesionMinMinutos()) {
                continue;
            }

            // Objetivos activos hoy, de mayor a menor ritmo (a igual ritmo, el examen mas cercano).
            List<Candidato> candidatos = new ArrayList<>();
            for (Objetivo objetivo : objetivos) {
                if (objetivo.activoEn(dia)) {
                    candidatos.add(new Candidato(objetivo, objetivo.ritmoMinutos(dia)));
                }
            }
            candidatos.sort(Comparator.comparingInt((Candidato c) -> -c.ritmo)
                    .thenComparing(c -> c.objetivo.fecha).thenComparing(c -> c.objetivo.materiaId));
            if (candidatos.size() > config.maxMateriasPorDia()) {
                candidatos = new ArrayList<>(candidatos.subList(0, config.maxMateriasPorDia()));
            }
            if (candidatos.isEmpty()) {
                continue; // dia sin materias activas: queda libre
            }

            repartirMinutos(candidatos, cupoDelDia, dia);
            int colocados = 0;
            for (Candidato candidato : candidatos) {
                colocados += colocarSesiones(candidato, dia, huecos, sesiones);
            }
            usadoPorSemana.merge(Calendario.semanaDe(dia), colocados, Integer::sum);
        }
    }

    // Decide cuantos minutos de hoy le tocan a cada candidato. Si el cupo alcanza para el
    // ritmo de todos, cada uno recibe su ritmo; si no alcanza, el cupo se reparte en
    // proporcion al ritmo (ponderado por el peso de la evaluacion, para que cuando falta
    // tiempo se priorice lo que mas vale).
    private void repartirMinutos(List<Candidato> candidatos, int cupo, LocalDate dia) {
        int sumaRitmo = candidatos.stream().mapToInt(c -> c.ritmo).sum();
        double sumaPonderada = candidatos.stream().mapToDouble(c -> c.ritmo * c.objetivo.factorPeso).sum();
        for (Candidato c : candidatos) {
            double minutos = sumaRitmo <= cupo ? c.ritmo : cupo * (c.ritmo * c.objetivo.factorPeso) / sumaPonderada;
            int redondeado = (int) (Math.ceil(minutos / 15.0) * 15);
            int tope = c.objetivo.disponibleHoy(dia);
            // Nunca menos que una sesion minima, ni mas que lo que le falta.
            c.minutos = Math.min(tope, Math.max(config.sesionMinMinutos(), redondeado));
        }
        // El redondeo puede pasarse del cupo: se le quita primero a quien menos pesa (ritmo x peso).
        int total = candidatos.stream().mapToInt(c -> c.minutos).sum();
        List<Candidato> menosPrioritarioPrimero = new ArrayList<>(candidatos);
        menosPrioritarioPrimero.sort(Comparator.comparingDouble(c -> c.ritmo * c.objetivo.factorPeso));
        for (Candidato c : menosPrioritarioPrimero) {
            if (total <= cupo) {
                break;
            }
            while (total > cupo && c.minutos - 15 >= config.sesionMinMinutos()) {
                c.minutos -= 15;
                total -= 15;
            }
            if (total > cupo) {
                total -= c.minutos;
                c.minutos = 0;
            }
        }
    }

    // Convierte los minutos del dia de un candidato en sesiones dentro de los huecos libres.
    // Devuelve cuantos minutos pudo colocar.
    private int colocarSesiones(Candidato candidato, LocalDate dia, List<Intervalo> huecos, List<SesionPlanificada> sesiones) {
        Objetivo objetivo = candidato.objetivo;
        int porColocar = candidato.minutos;
        int colocados = 0;
        while (porColocar >= config.sesionMinMinutos()) {
            Pozo pozo = objetivo.siguientePozo(dia);
            if (pozo == null) {
                break;
            }
            boolean colocada = false;
            for (int i = 0; i < huecos.size() && !colocada; i++) {
                Intervalo hueco = huecos.get(i);
                int largo = Calendario.largoDeSesion(config, pozo.minutos, porColocar, (int) hueco.minutos());
                if (largo == 0) {
                    continue;
                }
                LocalDateTime fin = hueco.inicio().plusMinutes(largo);
                sesiones.add(new SesionPlanificada(objetivo.materiaId, pozo.unidadId, objetivo.evaluacionId,
                        hueco.inicio(), fin, objetivo.prioridad, pozo.tipo, motivo(objetivo, pozo.tipo, dia, candidato.ritmo)));
                pozo.minutos -= largo;
                porColocar -= largo;
                colocados += largo;
                if (fin.isBefore(hueco.fin())) {
                    huecos.set(i, new Intervalo(fin, hueco.fin()));
                } else {
                    huecos.remove(i);
                }
                colocada = true;
            }
            if (!colocada) {
                break; // no hay un hueco donde entre otra sesion
            }
            objetivo.limpiarPozosVacios();
        }
        return colocados;
    }

    // Frase que explica por que se puso esa sesion ese dia.
    private String motivo(Objetivo objetivo, TipoActividad tipo, LocalDate dia, int ritmo) {
        long dias = ChronoUnit.DAYS.between(dia, objetivo.fecha);
        if (tipo == TipoActividad.REPASO) {
            return "Repaso final: " + (dias == 1 ? "queda 1 día" : "quedan " + dias + " días") + " para " + objetivo.nombreCompleto();
        }
        String etiqueta = ritmo >= RITMO_ALTO_MINUTOS ? "alto" : ritmo >= RITMO_MEDIO_MINUTOS ? "medio" : "bajo";
        return objetivo.nombreCompleto() + (dias == 1 ? " mañana" : " en " + dias + " días") + ", ritmo " + etiqueta;
    }

    // ---- Paso 4: sobrecarga e informe de viabilidad -----------------------

    private List<Sobrecarga> sobrecargas(List<Objetivo> objetivos) {
        List<Sobrecarga> resultado = new ArrayList<>();
        for (Objetivo objetivo : objetivos) {
            if (objetivo.faltante() > 0) {
                resultado.add(new Sobrecarga(objetivo.evaluacionId, objetivo.evaluacionTitulo, objetivo.faltante()));
            }
        }
        return resultado;
    }

    // Por cada evaluacion: lo que hace falta, lo que hay disponible hasta su fecha (sin lo
    // que necesitan las evaluaciones anteriores, que se preparan primero) y lo que no entro.
    private List<InformeObjetivo> informe(List<Objetivo> objetivos, Map<LocalDate, Integer> capacidad, LocalDate hoy) {
        List<InformeObjetivo> informe = new ArrayList<>();
        int comprometido = 0;
        for (Objetivo objetivo : objetivos) { // ya estan ordenados por fecha
            int hastaSuFecha = capacidad.entrySet().stream()
                    .filter(e -> e.getKey().isBefore(objetivo.fecha))
                    .mapToInt(Map.Entry::getValue).sum();
            int disponibles = Math.max(0, hastaSuFecha - comprometido);
            int necesarios = objetivo.totalMinutos;
            int faltante = objetivo.faltante();

            EstadoViabilidad estado;
            if (faltante > 0 || necesarios > disponibles) {
                estado = EstadoViabilidad.SOBRECARGA;
            } else if (necesarios > config.umbralAjustado() * disponibles) {
                estado = EstadoViabilidad.AJUSTADO;
            } else {
                estado = EstadoViabilidad.OK;
            }
            informe.add(new InformeObjetivo(objetivo.materiaId, objetivo.materiaNombre, objetivo.evaluacionId,
                    objetivo.evaluacionTitulo, objetivo.fecha, necesarios, disponibles, faltante, estado));
            comprometido += necesarios;
        }
        return informe;
    }

    // ---- Estructuras internas ---------------------------------------------

    // Una materia con la evaluacion que hay que preparar y todo lo que falta para llegar.
    private static class Objetivo {
        final Integer materiaId;
        final String materiaNombre;
        final Integer evaluacionId;
        final String evaluacionTitulo;
        final LocalDate fecha;
        final int prioridad;
        final double factorPeso; // pondera el reparto cuando falta tiempo: 0,5 a 1,5
        final List<Pozo> unidades;
        final Map<Integer, Integer> fijoEstudio; // minutos de sesiones fijas (replanificacion) por unidad
        final Map<Integer, Integer> fijoRepaso;
        int totalMinutos; // lo que falta ubicar (sin lo que ya esta fijo); se define en prepararPozos

        List<Pozo> estudio = new ArrayList<>();
        List<Pozo> repaso = new ArrayList<>();
        List<LocalDate> diasConTiempo = new ArrayList<>(); // dias antes de la evaluacion con tiempo para estudiar
        LocalDate inicioRepaso; // null si no hay lugar para una etapa de repaso

        Objetivo(MateriaEntrada materia, EvaluacionEntrada evaluacion, List<Pozo> unidades, int prioridad,
                 Map<Integer, Integer> fijoEstudio, Map<Integer, Integer> fijoRepaso) {
            this.materiaId = materia.id();
            this.materiaNombre = materia.nombre();
            this.evaluacionId = evaluacion.id();
            this.evaluacionTitulo = evaluacion.titulo();
            this.fecha = evaluacion.fecha();
            this.prioridad = prioridad;
            this.factorPeso = 0.5 + (evaluacion.peso() == null ? 5 : Math.min(evaluacion.peso(), 10)) / 10.0;
            this.unidades = unidades;
            this.fijoEstudio = fijoEstudio;
            this.fijoRepaso = fijoRepaso;
            this.totalMinutos = unidades.stream().mapToInt(u -> u.minutos).sum();
        }

        // Separa el trabajo en ESTUDIO y REPASO. El repaso (20 % de cada unidad, en multiplos
        // de 30 minutos) solo existe si hay mas dias con tiempo que los dedicados a repasar:
        // si no, todo es estudio.
        void prepararPozos(Map<LocalDate, Integer> capacidad, ConfiguracionMotor config) {
            for (Map.Entry<LocalDate, Integer> dia : capacidad.entrySet()) {
                if (dia.getKey().isBefore(fecha) && dia.getValue() >= config.sesionMinMinutos()) {
                    diasConTiempo.add(dia.getKey());
                }
            }
            boolean hayRepaso = diasConTiempo.size() > config.repasoFinalDias();
            if (hayRepaso) {
                inicioRepaso = diasConTiempo.get(diasConTiempo.size() - config.repasoFinalDias());
            }
            for (Pozo unidad : unidades) {
                int paraRepaso = hayRepaso
                        ? (int) Math.round(unidad.minutos * config.repasoProporcion() / 30.0) * 30 : 0;
                // Lo que ya esta fijo (sesiones congeladas) se descuenta del estudio o del repaso.
                int paraEstudio = unidad.minutos - paraRepaso - fijoEstudio.getOrDefault(unidad.unidadId, 0);
                int repasoRestante = paraRepaso - fijoRepaso.getOrDefault(unidad.unidadId, 0);
                if (paraEstudio > 0) {
                    estudio.add(new Pozo(unidad.unidadId, paraEstudio));
                }
                if (repasoRestante > 0) {
                    repaso.add(new Pozo(unidad.unidadId, repasoRestante, TipoActividad.REPASO));
                }
            }
            totalMinutos = pendienteEstudio() + pendienteRepaso();
        }

        boolean enRepaso(LocalDate dia) {
            return inicioRepaso != null && !dia.isBefore(inicioRepaso);
        }

        int pendienteEstudio() {
            return estudio.stream().mapToInt(p -> p.minutos).sum();
        }

        int pendienteRepaso() {
            return repaso.stream().mapToInt(p -> p.minutos).sum();
        }

        int faltante() {
            return pendienteEstudio() + pendienteRepaso();
        }

        // Lo que se puede trabajar hoy: el estudio y, en los dias de repaso, tambien el repaso.
        int disponibleHoy(LocalDate dia) {
            return enRepaso(dia) ? faltante() : pendienteEstudio();
        }

        boolean activoEn(LocalDate dia) {
            return dia.isBefore(fecha) && disponibleHoy(dia) > 0;
        }

        // Ritmo requerido: minutos pendientes / dias con tiempo que quedan (desde hoy). Antes del
        // repaso se cuenta solo el estudio y los dias hasta que empiece el repaso.
        int ritmoMinutos(LocalDate dia) {
            boolean repasando = enRepaso(dia);
            long dias = diasConTiempo.stream()
                    .filter(d -> !d.isBefore(dia) && (repasando || inicioRepaso == null || d.isBefore(inicioRepaso)))
                    .count();
            return (int) Math.ceil(disponibleHoy(dia) / (double) Math.max(1, dias));
        }

        // De donde sale la proxima sesion: primero el estudio pendiente, en orden de unidades; en
        // los dias de repaso, cuando ya no queda estudio, el repaso.
        Pozo siguientePozo(LocalDate dia) {
            if (!estudio.isEmpty()) {
                return estudio.get(0);
            }
            if (enRepaso(dia) && !repaso.isEmpty()) {
                return repaso.get(0);
            }
            return null;
        }

        void limpiarPozosVacios() {
            estudio.removeIf(p -> p.minutos <= 0);
            repaso.removeIf(p -> p.minutos <= 0);
        }

        // "Parcial 1 de Analisis"; si el titulo ya nombra la materia no se repite.
        String nombreCompleto() {
            return evaluacionTitulo.toLowerCase().contains(materiaNombre.toLowerCase())
                    ? evaluacionTitulo : evaluacionTitulo + " de " + materiaNombre;
        }
    }

    // Un objetivo activo en el dia, con su ritmo y los minutos que se le asignan.
    private static class Candidato {
        final Objetivo objetivo;
        final int ritmo;
        int minutos;

        Candidato(Objetivo objetivo, int ritmo) {
            this.objetivo = objetivo;
            this.ritmo = ritmo;
        }
    }
}
