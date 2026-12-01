package com.saap.agente.service;

import com.saap.agente.dto.AccionSugerida;
import com.saap.agente.dto.FuenteMaterial;
import com.saap.agente.dto.MensajeChatRequest;
import com.saap.agente.dto.MensajeHistorialResponse;
import com.saap.agente.dto.RespuestaChat;
import com.saap.agente.dto.ResumenResponse;
import com.saap.agente.ia.AgenteIA;
import com.saap.agente.ia.AgenteNoDisponibleException;
import com.saap.agente.ia.EstadoAgente;
import com.saap.agente.ia.FragmentoMaterial;
import com.saap.agente.ia.Intencion;
import com.saap.agente.ia.Interpretacion;
import com.saap.agente.ia.RespuestaMaterial;
import com.saap.agente.ia.MensajeIA;
import com.saap.agente.model.ConversacionAgente;
import com.saap.agente.model.MensajeConversacion;
import com.saap.agente.repository.ConversacionRepository;
import com.saap.material.rag.EmbeddingsNoDisponibleException;
import com.saap.material.rag.CorpusNoDisponibleException;
import com.saap.material.rag.FragmentoEncontrado;
import com.saap.material.rag.RecuperadorFragmentos;
import com.saap.common.util.ZonaHoraria;
import com.saap.planificacion.dto.BloqueDisponibilidadResponse;
import com.saap.planificacion.dto.EventoPlanRequest;
import com.saap.planificacion.dto.ExcepcionDisponibilidadRequest;
import com.saap.planificacion.dto.PlanRequest;
import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.ReplanificacionResponse;
import com.saap.planificacion.dto.SobrecargaResponse;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.excepcion.HoraInvalidaException;
import com.saap.planificacion.excepcion.SuperposicionBloqueException;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.service.DisponibilidadService;
import com.saap.planificacion.service.PlanService;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

// CU-05: chat con el agente planificador.
//
// La IA solo INTERPRETA el mensaje (que quiere hacer el estudiante) y redacta una frase.
// Lo que se hace de verdad lo hace el backend con sus servicios de siempre: el plan lo calcula
// el motor de planificacion (CU-03/CU-04), las excepciones de disponibilidad pasan por las
// mismas validaciones que CU-02. Asi los planes salen siempre del mismo algoritmo y la IA no
// puede modificar nada por fuera de una lista cerrada de acciones.
//
// Reglas de seguridad de lo que se cambia desde el chat:
//  - Armar una propuesta de plan o de replanificacion NO guarda nada: confirmarla es un boton.
//  - Cargar un dia sin tiempo (o tiempo extra) si se guarda, porque es una instruccion explicita
//    del estudiante y es facil de revertir: se informa exactamente lo que se hizo y se ofrece
//    un boton para deshacerlo.
//
// Fallback (E1): si la IA no esta disponible, se informa y se ofrece el planificador automatico.
//
// No es transaccional a proposito: la llamada a la IA puede tardar y no debe mantener abierta
// una conexion de base de datos; cada servicio que se usa tiene su propia transaccion.
@Service
public class AgenteService {

    static final String TIPO_AGENTE = "PLANIFICADOR";
    private static final int VENTANA_HISTORIAL = 10;
    private static final int MENSAJES_DEL_HISTORIAL = 60;

    static final String MENSAJE_FUERA_DE_ALCANCE =
        "No puedo responder a esa consulta. Mi función se limita a organizar, planificar y hacer seguimiento de tu estudio: "
            + "no actúo como tutor de contenidos ni como asistente general, así que no puedo hacerte tareas ni "
            + "trabajos completos ni ayudarte con otros temas. Lo que sí puedo hacer es armar o ajustar tu plan, reorganizarlo si se te "
            + "complicó la semana, contarte cómo venís o explicarte un tema usando solo el material que subiste. "
            + "¿Seguimos con tu planificación?";

    // RAG: hay material en el corpus pero nada parecido a la pregunta (o los fragmentos no la contestan). Fijo:
    // lo escribe el sistema, nunca la IA, para que no pueda "rellenar" con lo que sabe.
    static final String MENSAJE_SIN_RESULTADOS_MATERIAL =
        "No encuentro eso en tu material. Solo puedo explicarte temas que estén en tu biblioteca del asistente, es decir, en los "
            + "materiales que agregaste desde la sección Material. Probá reformular la pregunta o agregar a la biblioteca el apunte donde está.";

    // RAG: el estudiante todavia no agrego ningun material a su corpus de conocimiento. Fijo, y se ofrece ir a Material.
    static final String MENSAJE_CORPUS_VACIO =
        "Todavía no agregaste material a tu biblioteca del asistente, así que no tengo de dónde sacar la explicación. "
            + "Para que pueda ayudarte con los temas, entrá a la sección Material y tocá «Agregar a la biblioteca» en los archivos "
            + "que quieras que consulte (o marcá esa casilla al subirlos).";

    // RAG: fallo el servicio de embeddings (sin API key, sin conexion...) o la base vectorial (Qdrant), asi que no se puede buscar.
    static final String MENSAJE_MATERIAL_NO_DISPONIBLE =
        "No pude buscar en tu material en este momento, así que por ahora no puedo explicarte temas. Podés intentar de nuevo "
            + "en un rato; mientras tanto puedo ayudarte con tu plan de estudio.";

    static final String MENSAJE_FALLBACK =
        "No pude comunicarme con el asistente de IA en este momento, así que por ahora no puedo conversar. "
            + "Mientras tanto podés usar el planificador automático: genera tu plan con tus materias y tu disponibilidad, sin necesidad de IA.";

    private static final List<String> MESES = List.of("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic");

    private final AgenteIA agente;
    private final ContextoAcademicoService contexto;
    private final PlanService planService;
    private final DisponibilidadService disponibilidadService;
    private final ResumenService resumenService;
    private final RecuperadorFragmentos recuperador;
    private final ConversacionRepository conversaciones;
    private final Clock reloj;

    public AgenteService(
        AgenteIA agente,
        ContextoAcademicoService contexto,
        PlanService planService,
        DisponibilidadService disponibilidadService,
        ResumenService resumenService,
        RecuperadorFragmentos recuperador,
        ConversacionRepository conversaciones,
        Clock reloj
    ) {
        this.agente = agente;
        this.contexto = contexto;
        this.planService = planService;
        this.disponibilidadService = disponibilidadService;
        this.resumenService = resumenService;
        this.recuperador = recuperador;
        this.conversaciones = conversaciones;
        this.reloj = reloj;
    }

    // ---- Chat -----------------------------------------------------------------

    public RespuestaChat conversar(Integer usuarioId, MensajeChatRequest request) {
        String mensaje = request.mensaje().trim();
        ConversacionAgente conversacion = conversaciones
            .findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(usuarioId, TIPO_AGENTE)
            .orElseGet(() -> new ConversacionAgente(usuarioId, TIPO_AGENTE, LocalDateTime.now(reloj)));

        RespuestaChat respuesta;
        try {
            Interpretacion interpretacion = agente.interpretar(contexto.construir(usuarioId), historialParaLaIA(conversacion), mensaje);
            respuesta = ejecutar(usuarioId, interpretacion, mensaje);
        } catch (AgenteNoDisponibleException ex) {
            respuesta = new RespuestaChat(MENSAJE_FALLBACK, "NO_DISPONIBLE", false, MensajeConversacion.TEXTO, null, null,
                List.of(AccionSugerida.de("IR_PLAN", "Usar el planificador automático")));
        }

        LocalDateTime ahora = LocalDateTime.now(reloj);
        conversacion.agregar(new MensajeConversacion(MensajeConversacion.USUARIO, MensajeConversacion.TEXTO, mensaje, ahora));
        conversacion.agregar(new MensajeConversacion(MensajeConversacion.AGENTE, respuesta.tipoMensaje(), respuesta.respuesta(), ahora));
        conversaciones.save(conversacion);
        return respuesta;
    }

    public List<MensajeHistorialResponse> historial(Integer usuarioId) {
        return conversaciones.findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(usuarioId, TIPO_AGENTE)
            .map(conversacion -> {
                List<MensajeConversacion> mensajes = conversacion.getMensajes();
                return mensajes.subList(Math.max(0, mensajes.size() - MENSAJES_DEL_HISTORIAL), mensajes.size()).stream()
                    .map(m -> new MensajeHistorialResponse(m.getRol(), m.getTipo(), m.getContenido(), ZonaHoraria.aLocal(m.getFecha())))
                    .toList();
            })
            .orElse(List.of());
    }

    // Borra todas las conversaciones del usuario (empezar de cero).
    public void borrarHistorial(Integer usuarioId) {
        conversaciones.deleteAll(conversaciones.findByUsuarioId(usuarioId));
    }

    // CU-10: el resumen se guarda en el historial como un mensaje de tipo RESUMEN.
    public ResumenResponse resumen(Integer usuarioId, LocalDate desde, LocalDate hasta) {
        ResumenResponse resumen = resumenService.generar(usuarioId, desde, hasta);
        if (resumen.resumen() != null) {
            ConversacionAgente conversacion = conversaciones
                .findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(usuarioId, TIPO_AGENTE)
                .orElseGet(() -> new ConversacionAgente(usuarioId, TIPO_AGENTE, LocalDateTime.now(reloj)));
            conversacion.agregar(new MensajeConversacion(MensajeConversacion.AGENTE, MensajeConversacion.RESUMEN, resumen.resumen(), LocalDateTime.now(reloj)));
            conversaciones.save(conversacion);
        }
        return resumen;
    }

    public EstadoAgente estado() {
        return agente.estado();
    }

    // ---- Ejecucion de lo que pidio el estudiante ----------------------------------------

    private RespuestaChat ejecutar(Integer usuarioId, Interpretacion i, String mensaje) {
        return switch (i.intencion()) {
            case GENERAR_PLAN -> generarPlan(usuarioId, i, "");
            case REPLANIFICAR -> replanificar(usuarioId, i);
            case BLOQUEAR_DIA -> cargarExcepcion(usuarioId, i, false);
            case AGREGAR_TIEMPO -> cargarExcepcion(usuarioId, i, true);
            case RESUMEN -> resumenEnElChat(usuarioId, i);
            // RAG: la IA solo clasifico; la respuesta sale de buscar en el material del estudiante.
            case CONSULTAR_MATERIAL -> consultarMaterial(usuarioId, mensaje);
            // La respuesta es fija: no depende de lo que escriba la IA.
            case FUERA_DE_ALCANCE -> texto(i.intencion(), MENSAJE_FUERA_DE_ALCANCE);
            case CONSULTAR, CONVERSAR -> texto(i.intencion(),
                i.respuesta().isBlank() ? "Contame qué necesitás: puedo armar tu plan, reorganizarlo o contarte cómo venís." : i.respuesta());
        };
    }

    // Aplica la replanificacion que propuso el chat. El motivo es el cambio de disponibilidad, que es
    // lo unico que el asistente replanifica hoy (ver replanificar y las excepciones de disponibilidad).
    public com.saap.planificacion.dto.PlanResponse aplicarReplanificacion(Integer usuarioId, Integer planId) {
        return planService.actualizar(usuarioId, planId,
            com.saap.planificacion.model.OrigenReplanificacion.ASISTENTE,
            com.saap.planificacion.model.MotivoReplanificacion.CAMBIO_DISPONIBILIDAD);
    }

    private RespuestaChat generarPlan(Integer usuarioId, Interpretacion i, String anticipo) {
        TipoPlan tipo = i.tipoPlan() != null ? i.tipoPlan() : TipoPlan.POR_EXAMEN;
        try {
            PropuestaPlanResponse propuesta = planService.generar(usuarioId, new PlanRequest(tipo.name()));
            String texto = unir(anticipo, i.respuesta(), describir(propuesta));
            return new RespuestaChat(texto, Intencion.GENERAR_PLAN.name(), true, MensajeConversacion.PLAN_SUGERIDO, propuesta, null,
                List.of(
                    AccionSugerida.de("CONFIRMAR_PLAN", "Confirmar plan", "tipo", tipo.name()),
                    AccionSugerida.de("VER_PLAN", "Ver en el calendario")));
        } catch (InformacionInsuficienteException ex) {
            // CU-03 E2: falta informacion; se le dice que cargar.
            return texto(Intencion.GENERAR_PLAN, unir(anticipo, ex.getMessage()));
        }
    }

    private RespuestaChat replanificar(Integer usuarioId, Interpretacion i) {
        try {
            ReplanificacionResponse replan = planService.proponerReplanificacion(usuarioId, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));
            return new RespuestaChat(unir(i.respuesta(), describir(replan)), Intencion.REPLANIFICAR.name(), true, MensajeConversacion.PLAN_SUGERIDO,
                null, replan, accionesDeReplan(replan, null));
        } catch (PlanNoEncontradoException ex) {
            // Sin plan activo no hay nada que replanificar: se arma uno.
            return generarPlan(usuarioId, i, "Todavía no tenés un plan activo, así que te armo uno.");
        } catch (InformacionInsuficienteException ex) {
            return texto(Intencion.REPLANIFICAR, ex.getMessage());
        }
    }

    // BLOQUEAR_DIA (agregaTiempo = false) y AGREGAR_TIEMPO (agregaTiempo = true): se guarda
    // la excepcion de disponibilidad y se propone como queda el plan.
    private RespuestaChat cargarExcepcion(Integer usuarioId, Interpretacion i, boolean agregaTiempo) {
        Intencion intencion = agregaTiempo ? Intencion.AGREGAR_TIEMPO : Intencion.BLOQUEAR_DIA;
        LocalDate hoy = ZonaHoraria.ahoraLocal(reloj).toLocalDate();

        if (i.fecha() == null) {
            return texto(intencion, "No llegué a entender para qué día es. ¿Me lo decís de nuevo? Por ejemplo: \"el martes no puedo\".");
        }
        if (i.fecha().isBefore(hoy)) {
            return texto(intencion, "Esa fecha ya pasó. ¿Para qué día querés cargarlo?");
        }
        if (agregaTiempo && (i.horaInicio() == null || i.horaFin() == null)) {
            return texto(intencion, "¿Entre qué horas tenés tiempo ese día? Por ejemplo: \"el sábado tengo libre de 10 a 14\".");
        }
        // Sin horas, "no puedo" significa todo el dia.
        LocalTime inicio = i.horaInicio() != null ? i.horaInicio() : LocalTime.of(0, 0);
        LocalTime fin = i.horaFin() != null ? i.horaFin() : LocalTime.of(23, 59);

        BloqueDisponibilidadResponse bloque;
        try {
            bloque = disponibilidadService.agregarExcepcion(usuarioId, new ExcepcionDisponibilidadRequest(i.fecha(), inicio, fin, agregaTiempo));
        } catch (SuperposicionBloqueException ex) {
            return texto(intencion, "Ya tenés cargado otro horario ese día que se superpone con ese. Revisalo en la pantalla de Disponibilidad.");
        } catch (HoraInvalidaException ex) {
            // Las horas las valida DisponibilidadService (fin posterior al inicio; 00:00 y los horarios que
            // cruzan la medianoche tienen su propia regla): se cuenta el motivo y se pide de nuevo.
            return texto(intencion, ex.getMessage() + ". ¿Me lo repetís?");
        }

        boolean diaCompleto = inicio.equals(LocalTime.of(0, 0)) && fin.equals(LocalTime.of(23, 59));
        String hecho = (agregaTiempo ? "Anoté tiempo extra el " : "Bloqueé el ") + fecha(i.fecha())
            + (diaCompleto ? "" : ", de " + inicio + " a " + fin) + ".";
        if (bloque.aviso() != null) {
            hecho += " " + bloque.aviso();
        }
        AccionSugerida deshacer = AccionSugerida.de("DESHACER_EXCEPCION", "Deshacer", "bloqueId", bloque.id());

        try {
            ReplanificacionResponse replan = planService.proponerReplanificacion(usuarioId, new EventoPlanRequest("CAMBIO_DISPONIBILIDAD", null));
            return new RespuestaChat(unir(i.respuesta(), hecho, describir(replan)), intencion.name(), true, MensajeConversacion.PLAN_SUGERIDO,
                null, replan, accionesDeReplan(replan, deshacer));
        } catch (PlanNoEncontradoException ex) {
            return new RespuestaChat(unir(i.respuesta(), hecho, "Todavía no tenés un plan activo: pedime que te arme uno."), intencion.name(), true,
                MensajeConversacion.TEXTO, null, null, List.of(deshacer));
        } catch (InformacionInsuficienteException ex) {
            return new RespuestaChat(unir(i.respuesta(), hecho, ex.getMessage()), intencion.name(), true,
                MensajeConversacion.TEXTO, null, null, List.of(deshacer));
        }
    }

    private RespuestaChat resumenEnElChat(Integer usuarioId, Interpretacion i) {
        ResumenResponse resumen = resumenService.generar(usuarioId, null, null);
        if (resumen.resumen() != null) {
            return new RespuestaChat(resumen.resumen(), Intencion.RESUMEN.name(), true, MensajeConversacion.RESUMEN, null, null,
                List.of(AccionSugerida.de("IR_DASHBOARD", "Ver mis métricas")));
        }
        // E1 (faltan datos) o E2 (falla la IA): el mensaje explica y se ofrece el dashboard.
        // generadoConIA es false solo cuando falla la IA (E2); si faltan datos (E1) el asistente respondio bien.
        return new RespuestaChat(resumen.mensaje(), Intencion.RESUMEN.name(), resumen.datosInsuficientes(),
            MensajeConversacion.TEXTO, null, null, List.of(AccionSugerida.de("IR_DASHBOARD", "Ver mis métricas")));
    }

    // RAG (ver docs/12-plan-rag.md). El estudiante pregunta por un tema; el flujo es:
    //   0. si el estudiante todavia no agrego nada a su corpus de conocimiento, texto fijo que explica como hacerlo;
    //   1. se buscan en su CORPUS (solo en el) los fragmentos mas parecidos a la pregunta (embeddings + coseno);
    //   2. si no hay ninguno suficientemente parecido, se responde con un texto fijo y NO se llama a la IA;
    //   3. si hay, la IA redacta la respuesta usando SOLO esos fragmentos (o dice que no alcanzan);
    //   4. el sistema agrega las fuentes (los materiales usados), no la IA.
    // Asi, aunque la IA clasifique mal un pedido ajeno (una receta), sin material relacionado no responde.
    private RespuestaChat consultarMaterial(Integer usuarioId, String pregunta) {
        List<FragmentoEncontrado> encontrados;
        try {
            if (recuperador.corpusVacio(usuarioId)) {
                return new RespuestaChat(MENSAJE_CORPUS_VACIO, Intencion.CONSULTAR_MATERIAL.name(), true, MensajeConversacion.TEXTO,
                    null, null, List.of(AccionSugerida.de("IR_MATERIAL", "Ir a Material")));
            }
            encontrados = recuperador.buscar(usuarioId, null, pregunta);
        } catch (EmbeddingsNoDisponibleException | CorpusNoDisponibleException ex) {
            return new RespuestaChat(MENSAJE_MATERIAL_NO_DISPONIBLE, Intencion.CONSULTAR_MATERIAL.name(), false,
                MensajeConversacion.TEXTO, null, null, List.of());
        }
        if (encontrados.isEmpty()) {
            return texto(Intencion.CONSULTAR_MATERIAL, MENSAJE_SIN_RESULTADOS_MATERIAL);
        }

        List<FragmentoMaterial> paraLaIA = encontrados.stream().map(f -> new FragmentoMaterial(f.titulo(), f.texto())).toList();
        RespuestaMaterial respuesta = agente.responderConMaterial(pregunta, paraLaIA);
        if (!respuesta.respondida()) {
            return texto(Intencion.CONSULTAR_MATERIAL, MENSAJE_SIN_RESULTADOS_MATERIAL);
        }

        List<FuenteMaterial> fuentes = fuentesUsadas(encontrados, respuesta.fuentes());
        String titulos = fuentes.stream().map(FuenteMaterial::titulo).collect(Collectors.joining(", "));
        String texto = respuesta.respuesta() + "\n\n" + (fuentes.size() == 1 ? "Fuente: " : "Fuentes: ") + titulos;
        return new RespuestaChat(texto, Intencion.CONSULTAR_MATERIAL.name(), true, MensajeConversacion.TEXTO, null, null, List.of(), fuentes);
    }

    // Los materiales de los fragmentos que uso la IA, sin repetir y en orden. Si la IA no indico ninguno
    // valido se citan los de todos los fragmentos que se le dieron (es de donde salio la respuesta).
    private List<FuenteMaterial> fuentesUsadas(List<FragmentoEncontrado> encontrados, List<Integer> usadas) {
        List<Integer> posiciones = usadas.stream().filter(p -> p >= 0 && p < encontrados.size()).toList();
        if (posiciones.isEmpty()) {
            posiciones = java.util.stream.IntStream.range(0, encontrados.size()).boxed().toList();
        }
        java.util.Map<String, FuenteMaterial> fuentes = new java.util.LinkedHashMap<>();
        for (int posicion : posiciones) {
            FragmentoEncontrado f = encontrados.get(posicion);
            fuentes.putIfAbsent(f.materialId(), new FuenteMaterial(f.materialId(), f.titulo()));
        }
        return List.copyOf(fuentes.values());
    }

    // ---- Textos y ayudas ----------------------------------------------------------------

    private RespuestaChat texto(Intencion intencion, String texto) {
        return new RespuestaChat(texto, intencion.name(), true, MensajeConversacion.TEXTO, null, null, List.of());
    }

    // Si el plan ya se ajusta a lo pedido no hay nada para confirmar: solo se ofrece verlo (y deshacer).
    private List<AccionSugerida> accionesDeReplan(ReplanificacionResponse replan, AccionSugerida deshacer) {
        List<AccionSugerida> acciones = new ArrayList<>();
        if (!replan.agregadas().isEmpty() || !replan.eliminadas().isEmpty()) {
            acciones.add(AccionSugerida.de("CONFIRMAR_CAMBIOS", "Confirmar cambios", "planId", replan.planId()));
        }
        acciones.add(AccionSugerida.de("VER_PLAN", "Ver en el calendario"));
        if (deshacer != null) {
            acciones.add(deshacer);
        }
        return acciones;
    }

    // Detalle de la propuesta, calculado por el sistema (no por la IA): cifras exactas y el criterio del motor.
    private String describir(PropuestaPlanResponse p) {
        StringBuilder texto = new StringBuilder("Armé una propuesta con ").append(p.actividades().size()).append(" sesiones, del ")
            .append(fecha(p.fechaInicio())).append(" al ").append(fecha(p.fechaFin())).append(" (unas ")
            .append(p.objetivoHorasDiarias().stripTrailingZeros().toPlainString().replace('.', ',')).append(" h por día).");
        if (!p.actividades().isEmpty()) {
            String primeras = p.actividades().stream().map(a -> a.materiaNombre()).distinct().limit(3).collect(Collectors.joining(", "));
            texto.append(" Empieza por ").append(primeras).append(": el motor prioriza las evaluaciones más cercanas y, a igual fecha, ")
                .append("las de más peso, más dificultad y más avance pendiente.");
        }
        texto.append(sobrecarga(p.sobrecargas()));
        texto.append(" Revisala y, si te sirve, confirmala.");
        return texto.toString();
    }

    private String describir(ReplanificacionResponse r) {
        if (r.agregadas().isEmpty() && r.eliminadas().isEmpty()) {
            return "Tu plan actual ya se ajusta a esto: no hace falta cambiar nada." + sobrecarga(r.sobrecargas());
        }
        return "Si aplicás el cambio, se quitan " + r.eliminadas().size() + " sesiones y se agregan " + r.agregadas().size()
            + " (otras " + r.sinCambios() + " quedan igual)." + sobrecarga(r.sobrecargas()) + " Revisalo y confirmalo si te sirve.";
    }

    private String sobrecarga(List<SobrecargaResponse> sobrecargas) {
        if (sobrecargas.isEmpty()) {
            return "";
        }
        String detalle = sobrecargas.stream()
            .map(s -> s.evaluacionTitulo() + " (faltan " + horas(s.faltanteMinutos()) + ")")
            .collect(Collectors.joining(", "));
        return " Ojo: con tu disponibilidad no alcanza el tiempo para " + detalle + ".";
    }

    private String horas(int minutos) {
        return minutos < 60 ? minutos + " min" : (minutos / 60) + " h" + (minutos % 60 == 0 ? "" : " " + (minutos % 60) + " min");
    }

    private String fecha(LocalDate fecha) {
        return fecha.getDayOfMonth() + " " + MESES.get(fecha.getMonthValue() - 1);
    }

    private String unir(String... partes) {
        return java.util.Arrays.stream(partes).filter(p -> p != null && !p.isBlank()).collect(Collectors.joining(" "));
    }

    private List<MensajeIA> historialParaLaIA(ConversacionAgente conversacion) {
        List<MensajeConversacion> mensajes = conversacion.getMensajes();
        return mensajes.subList(Math.max(0, mensajes.size() - VENTANA_HISTORIAL), mensajes.size()).stream()
            .map(m -> MensajeConversacion.USUARIO.equals(m.getRol()) ? MensajeIA.delUsuario(m.getContenido()) : MensajeIA.delAgente(m.getContenido()))
            .toList();
    }
}
