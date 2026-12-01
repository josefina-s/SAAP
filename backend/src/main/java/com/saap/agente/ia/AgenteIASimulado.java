package com.saap.agente.ia;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saap.common.util.ZonaHoraria;
import com.saap.planificacion.motor.TipoPlan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// AgenteIA SIN inteligencia artificial: interpreta los mensajes con reglas simples (palabras
// clave) y redacta con plantillas. NO es Kimi ni un modelo de lenguaje: entiende pocas frases.
//
// Para que sirve: probar y ensayar todo el flujo del agente sin API key ni internet (se activa
// con SAAP_AGENTE_PROVEEDOR=simulado), y como plan B del demo si falla la conexion. La aplicacion
// avisa cuando esta en este modo. Los tests automaticos usan una implementacion falsa propia y
// nunca llaman a la API real.
@Component
@ConditionalOnProperty(name = "saap.agente.proveedor", havingValue = "simulado")
public class AgenteIASimulado implements AgenteIA {

    // Resolver tareas: el agente no lo hace (el texto ya viene sin acentos).
    private static final Pattern RESOLVER = Pattern.compile(
        "\\b(resolve(me|r)?|demostra(me|r)?|hace(me)? (la|el|mi) (tarea|ejercicio|tp|trabajo)|"
            + "ayudame con (el|la|este) (ejercicio|problema|tema))\\b");
    // Pedir que se explique un tema: se busca en el material del estudiante (RAG). El asistente simulado
    // no explica nada por su cuenta, solo reconoce el pedido.
    private static final Pattern EXPLICAR = Pattern.compile(
        "\\b(explica(me|r)?|que es|que son|que significa|definicion de|definime|"
            + "(resumi|resume|resumime) (el|la|este|esta|mi) (apunte|pdf|texto|libro|capitulo|clase|material|unidad)|"
            + "que dice (mi|el) (apunte|pdf|material|texto)|segun (mi|el) (apunte|pdf|material))\\b");
    // Temas que no tienen nada que ver con planificar el estudio (el texto ya viene sin acentos). Se mira
    // DESPUES de los pedidos de planificacion: "no puedo estudiar, voy al medico" es bloquear un dia.
    private static final Pattern AJENO = Pattern.compile(
        "\\b(receta|recetas|cocina|cocinar|ingredientes|python|javascript|codigo|programame|dolor|remedio|medicamento|"
            + "enfermedad|sintoma|sintomas|diagnostico|chiste|poema|cuento|horoscopo|clima|noticias|futbol|partido|"
            + "bitcoin|politica|presidente|pelicula|serie)\\b");
    private static final Pattern PARTE_MANANA = Pattern.compile("(a|por|en) la manana");
    private static final Pattern DIA_Y_MES = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})\\b");
    private static final Pattern RANGO_HORAS = Pattern.compile(
        "(?:de|desde)\\s+(?:las\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*(?:hs|h)?\\s*(?:a|hasta)\\s+(?:las\\s+)?(\\d{1,2})(?::(\\d{2}))?");

    private static final List<String> DIAS = List.of("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo");

    private final ObjectMapper json;
    private final Clock reloj;

    public AgenteIASimulado(ObjectMapper json, Clock reloj) {
        this.json = json;
        this.reloj = reloj;
    }

    @Override
    public Interpretacion interpretar(String contextoJson, List<MensajeIA> historial, String mensaje) {
        String texto = normalizar(mensaje);
        LocalDate hoy = ZonaHoraria.ahoraLocal(reloj).toLocalDate();

        if (RESOLVER.matcher(texto).find()) {
            return charla(Intencion.FUERA_DE_ALCANCE, "");
        }
        if (EXPLICAR.matcher(texto).find()) {
            return charla(Intencion.CONSULTAR_MATERIAL, "");
        }
        if (contieneAlguna(texto, "resumen", "como vengo", "como voy", "como me va", "mi evolucion", "mi desempeno")) {
            return charla(Intencion.RESUMEN, "Dale, te preparo un resumen de cómo venís.");
        }
        if (contieneAlguna(texto, "replanific", "recalcul", "reorganiz", "reacomod", "rearm")) {
            return charla(Intencion.REPLANIFICAR, "Dale, recalculo tu plan con lo que tenés hoy.");
        }

        LocalDate fecha = fechaDe(texto, hoy);
        boolean pideLiberar = contieneAlguna(texto, "tengo libre", "puedo estudiar", "tiempo extra", "tengo tiempo", "estoy libre");
        boolean pideBloquear = contieneAlguna(texto, "no puedo", "no voy a poder", "no tengo tiempo", "estoy ocupad", "no estoy disponible", "bloquea");

        // La negacion va primero: "no puedo estudiar" contiene "puedo estudiar".
        if (pideBloquear && fecha != null) {
            LocalTime[] horas = horasDe(texto);
            if (horas == null) {
                horas = parteDelDia(texto);
            }
            return new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido, bloqueo ese horario y reviso cómo queda tu plan.",
                null, fecha, horas == null ? null : horas[0], horas == null ? null : horas[1]);
        }

        if (pideLiberar && fecha != null) {
            LocalTime[] horas = horasDe(texto);
            if (horas == null) {
                return charla(Intencion.CONVERSAR, "¿Entre qué horas tenés tiempo ese día? Por ejemplo: \"el sábado tengo libre de 10 a 14\".");
            }
            return new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto, anoto ese tiempo extra y recalculo.", null, fecha, horas[0], horas[1]);
        }
        boolean pidePlan = contieneAlguna(texto, "armame", "armar", "arma el", "generame", "genera", "haceme", "hace un plan", "crea", "proponeme", "dame un plan", "quiero un plan", "necesito un plan", "plan por examen", "plan de aprendizaje", "mas parejo");
        if (pidePlan && (texto.contains("plan") || texto.contains("parejo"))) {
            TipoPlan tipo = contieneAlguna(texto, "parejo", "aprendizaje", "reparti", "sin apuro") ? TipoPlan.APRENDIZAJE : TipoPlan.POR_EXAMEN;
            String forma = tipo == TipoPlan.APRENDIZAJE ? "repartido de forma pareja" : "concentrado antes de tus evaluaciones";
            return new Interpretacion(Intencion.GENERAR_PLAN, "Dale, te armo una propuesta de plan " + forma + ".", tipo, null, null, null);
        }

        if (contieneAlguna(texto, "cuando", "proxim", "que evaluaciones", "que parcial", "que tengo", "cuanto falta")) {
            return charla(Intencion.CONSULTAR, respuestaConsulta(contextoJson));
        }
        if (AJENO.matcher(texto).find()) {
            return charla(Intencion.FUERA_DE_ALCANCE, "");
        }
        return charla(Intencion.CONVERSAR,
            "Soy el asistente de planificación de SAAP (en modo simulado: entiendo pocas frases). Puedo armarte un plan "
                + "(\"armame un plan\"), reorganizarlo (\"reorganizá mi plan\"), anotar días sin tiempo (\"el martes no puedo\") o "
                + "contarte tus fechas (\"cuándo es mi próximo parcial\").");
    }

    @Override
    public AlertaRedactada redactarAlerta(DesvioDetectado desvio) {
        return new AlertaRedactada(desvio.mensajeBase(), desvio.sugerenciaBase());
    }

    // RAG sin IA: no hay modelo que redacte, asi que se muestra el comienzo del fragmento mas parecido.
    // Sirve para ensayar el flujo completo sin API key; la explicacion real la da Kimi.
    @Override
    public RespuestaMaterial responderConMaterial(String pregunta, List<FragmentoMaterial> fragmentos) {
        if (fragmentos.isEmpty()) {
            return new RespuestaMaterial(false, "", List.of());
        }
        String texto = fragmentos.get(0).texto();
        String comienzo = texto.length() > 400 ? texto.substring(0, 400).trim() + "…" : texto;
        return new RespuestaMaterial(true, "Según tu material: " + comienzo, List.of(0));
    }

    @Override
    public String redactarResumen(String datosJson) {
        try {
            JsonNode d = json.readTree(datosJson);
            int minutos = d.path("horas").path("minutosTotales").asInt();
            StringBuilder texto = new StringBuilder();
            texto.append("En este período estudiaste ").append(tiempo(minutos)).append(" en ")
                .append(d.path("horas").path("sesiones").asInt()).append(" sesiones.");
            JsonNode porcentaje = d.path("cumplimiento").path("porcentaje");
            if (!porcentaje.isNull() && !porcentaje.isMissingNode()) {
                texto.append(" Cumpliste el ").append(porcentaje.asInt()).append("% de las actividades de tu plan que ya vencieron.");
            }
            texto.append("\n\nLogros:\n");
            texto.append("- ").append(d.path("horas").path("diasConEstudio").asInt()).append(" días con estudio registrado.\n");
            JsonNode promedio = d.path("notas").path("promedio");
            texto.append(promedio.isNull() || promedio.isMissingNode() ? "- Todavía no hay notas cargadas en el período.\n"
                : "- Tu promedio de notas en el período es " + promedio.asText() + ".\n");
            texto.append("\nPara mejorar:\n");
            int noCumplidas = d.path("cumplimiento").path("noCumplidas").asInt();
            texto.append(noCumplidas > 0 ? "- Quedaron " + noCumplidas + " actividades del plan sin cumplir.\n" : "- No hay actividades vencidas sin cumplir.\n");
            texto.append("\nRecomendaciones:\n- Revisá tu plan y replanificá si cambió tu semana.\n- Priorizá las evaluaciones más próximas.");
            return texto.toString();
        } catch (Exception ex) {
            throw new AgenteNoDisponibleException("El asistente simulado no pudo leer las métricas", ex);
        }
    }

    @Override
    public EstadoAgente estado() {
        return new EstadoAgente("simulado", true, "simulado (reglas, sin IA)", null);
    }

    // ---- Ayudas -----------------------------------------------------------------

    private Interpretacion charla(Intencion intencion, String respuesta) {
        return new Interpretacion(intencion, respuesta, null, null, null, null);
    }

    private boolean contieneAlguna(String texto, String... frases) {
        for (String frase : frases) {
            if (texto.contains(frase)) {
                return true;
            }
        }
        return false;
    }

    // En minusculas y sin acentos, para comparar sin preocuparse por como se escribio.
    static String normalizar(String texto) {
        return Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    // "el martes", "manana", "hoy" o "27/10". Un dia de la semana es el proximo (si hoy ya es ese dia, el de la semana que viene).
    private LocalDate fechaDe(String texto, LocalDate hoy) {
        Matcher fechaNumerica = DIA_Y_MES.matcher(texto);
        if (fechaNumerica.find()) {
            try {
                LocalDate fecha = LocalDate.of(hoy.getYear(), Integer.parseInt(fechaNumerica.group(2)), Integer.parseInt(fechaNumerica.group(1)));
                return fecha.isBefore(hoy) ? fecha.plusYears(1) : fecha;
            } catch (RuntimeException ex) {
                return null;
            }
        }
        for (int i = 0; i < DIAS.size(); i++) {
            if (texto.contains(DIAS.get(i))) {
                return hoy.with(TemporalAdjusters.next(DayOfWeek.of(i + 1)));
            }
        }
        if (texto.contains("pasado manana")) {
            return hoy.plusDays(2);
        }
        if (!PARTE_MANANA.matcher(texto).find() && texto.contains("manana")) {
            return hoy.plusDays(1);
        }
        return texto.contains("hoy") ? hoy : null;
    }

    private LocalTime[] horasDe(String texto) {
        Matcher rango = RANGO_HORAS.matcher(texto);
        if (!rango.find()) {
            return null;
        }
        try {
            LocalTime inicio = LocalTime.of(Integer.parseInt(rango.group(1)), rango.group(2) == null ? 0 : Integer.parseInt(rango.group(2)));
            LocalTime fin = LocalTime.of(Integer.parseInt(rango.group(3)), rango.group(4) == null ? 0 : Integer.parseInt(rango.group(4)));
            return new LocalTime[] {inicio, fin};
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private LocalTime[] parteDelDia(String texto) {
        if (PARTE_MANANA.matcher(texto).find()) {
            return new LocalTime[] {LocalTime.of(8, 0), LocalTime.of(13, 0)};
        }
        if (texto.contains("tarde")) {
            return new LocalTime[] {LocalTime.of(13, 0), LocalTime.of(20, 0)};
        }
        if (texto.contains("noche")) {
            return new LocalTime[] {LocalTime.of(20, 0), LocalTime.of(23, 59)};
        }
        return null;
    }

    // Responde "cuando es mi proximo parcial" con la evaluacion mas cercana del contexto.
    private String respuestaConsulta(String contextoJson) {
        try {
            JsonNode contexto = json.readTree(contextoJson);
            JsonNode proxima = null;
            String materiaProxima = null;
            for (JsonNode materia : contexto.path("materias")) {
                for (JsonNode evaluacion : materia.path("evaluaciones")) {
                    if (evaluacion.path("nota").isNull() && evaluacion.path("diasRestantes").asInt(-1) >= 0
                        && (proxima == null || evaluacion.path("diasRestantes").asInt() < proxima.path("diasRestantes").asInt())) {
                        proxima = evaluacion;
                        materiaProxima = materia.path("nombre").asText();
                    }
                }
            }
            if (proxima == null) {
                return "No tenés evaluaciones futuras cargadas. Podés agregarlas en cada materia.";
            }
            return "Tu próxima evaluación es " + proxima.path("titulo").asText() + " de " + materiaProxima + ", el "
                + proxima.path("fecha").asText() + " (en " + proxima.path("diasRestantes").asInt() + " días).";
        } catch (Exception ex) {
            return "No pude leer tus datos en este momento.";
        }
    }

    private String tiempo(int minutos) {
        return minutos < 60 ? minutos + " min" : (minutos / 60) + " h" + (minutos % 60 == 0 ? "" : " " + (minutos % 60) + " min");
    }
}
