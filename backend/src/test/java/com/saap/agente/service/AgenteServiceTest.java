package com.saap.agente.service;

import com.saap.agente.dto.AccionSugerida;
import com.saap.agente.dto.FuenteMaterial;
import com.saap.agente.dto.MensajeChatRequest;
import com.saap.agente.dto.MensajeHistorialResponse;
import com.saap.agente.dto.RespuestaChat;
import com.saap.agente.dto.ResumenResponse;
import com.saap.agente.ia.FakeAgenteIA;
import com.saap.agente.ia.Intencion;
import com.saap.agente.ia.RespuestaMaterial;
import com.saap.agente.ia.Interpretacion;
import com.saap.agente.model.ConversacionAgente;
import com.saap.agente.model.MensajeConversacion;
import com.saap.agente.repository.ConversacionRepository;
import com.saap.material.rag.EmbeddingsNoDisponibleException;
import com.saap.material.rag.FragmentoEncontrado;
import com.saap.material.rag.CorpusNoDisponibleException;
import com.saap.material.rag.RecuperadorFragmentos;
import com.saap.metricas.dto.DashboardResponse;
import com.saap.planificacion.dto.ActividadResponse;
import com.saap.planificacion.dto.BloqueDisponibilidadResponse;
import com.saap.planificacion.excepcion.HoraInvalidaException;
import com.saap.planificacion.dto.EventoPlanRequest;
import com.saap.planificacion.dto.ExcepcionDisponibilidadRequest;
import com.saap.planificacion.dto.PlanRequest;
import com.saap.planificacion.dto.PropuestaPlanResponse;
import com.saap.planificacion.dto.ReplanificacionResponse;
import com.saap.planificacion.dto.SobrecargaResponse;
import com.saap.planificacion.excepcion.InformacionInsuficienteException;
import com.saap.planificacion.excepcion.PlanNoEncontradoException;
import com.saap.planificacion.excepcion.SuperposicionBloqueException;
import com.saap.planificacion.motor.TipoPlan;
import com.saap.planificacion.service.DisponibilidadService;
import com.saap.planificacion.service.PlanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Tests de CU-05 (chat con el agente) con un agente falso y los servicios simulados.
// "Ahora" es lunes 26/10/2026, 09:00 en Buenos Aires.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AgenteServiceTest {

    private static final Integer USUARIO = 1;

    @Mock
    private ContextoAcademicoService contexto;
    @Mock
    private PlanService planService;
    @Mock
    private DisponibilidadService disponibilidadService;
    @Mock
    private ResumenService resumenService;
    @Mock
    private ConversacionRepository conversaciones;
    @Mock
    private RecuperadorFragmentos recuperador;

    private final FakeAgenteIA agente = new FakeAgenteIA();
    private final Clock reloj = Clock.fixed(Instant.parse("2026-10-26T12:00:00Z"), ZoneOffset.UTC);
    private AgenteService servicio;

    @BeforeEach
    void preparar() {
        servicio = new AgenteService(agente, contexto, planService, disponibilidadService, resumenService, recuperador, conversaciones, reloj);
        when(contexto.construir(USUARIO)).thenReturn("{\"hoy\":\"2026-10-26\"}");
        when(conversaciones.save(any(ConversacionAgente.class))).thenAnswer(i -> i.getArgument(0));
    }

    // ---- helpers ----------------------------------------------------------

    private MensajeChatRequest mensaje(String texto) {
        return new MensajeChatRequest(texto);
    }

    private Interpretacion interpretacion(Intencion intencion, String respuesta) {
        return new Interpretacion(intencion, respuesta, null, null, null, null);
    }

    private ActividadResponse sesion(String materia, int dia, int hora) {
        LocalDateTime inicio = LocalDateTime.of(2026, 10, dia, hora, 0);
        return new ActividadResponse(null, 1, materia, 11, "Unidad", 101, "Parcial", inicio, inicio.plusHours(2), 4, "PENDIENTE");
    }

    private PropuestaPlanResponse propuesta(List<SobrecargaResponse> sobrecargas) {
        return new PropuestaPlanResponse("POR_EXAMEN", LocalDate.of(2026, 10, 26), LocalDate.of(2026, 10, 30),
            new BigDecimal("2.40"), new BigDecimal("16.80"),
            List.of(sesion("Algebra", 26, 18), sesion("Algebra", 27, 18), sesion("Fisica", 28, 18)), sobrecargas);
    }

    private ReplanificacionResponse replanificacion(int agregadas, int eliminadas) {
        List<ActividadResponse> nuevas = java.util.stream.IntStream.range(0, agregadas).mapToObj(i -> sesion("Algebra", 28, 18)).toList();
        List<ActividadResponse> quitadas = java.util.stream.IntStream.range(0, eliminadas).mapToObj(i -> sesion("Algebra", 27, 18)).toList();
        return new ReplanificacionResponse(7, "POR_EXAMEN", nuevas, nuevas, quitadas, 5, List.of());
    }

    private BloqueDisponibilidadResponse bloque(int id, boolean disponible) {
        return new BloqueDisponibilidadResponse(id, false, null, LocalDate.of(2026, 10, 27), LocalTime.of(0, 0), LocalTime.of(23, 59), disponible, null);
    }

    private List<String> codigos(RespuestaChat respuesta) {
        return respuesta.acciones().stream().map(AccionSugerida::codigo).toList();
    }

    // ---- GENERAR_PLAN -----------------------------------------------------------------

    @Test
    void generarUnPlanDevuelveLaPropuestaDelMotorSinGuardarNada() {
        agente.interpretacion = new Interpretacion(Intencion.GENERAR_PLAN, "Dale, te armo una propuesta.", TipoPlan.APRENDIZAJE, null, null, null);
        when(planService.generar(eq(USUARIO), any(PlanRequest.class))).thenReturn(propuesta(List.of()));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("armame un plan parejo"));

        assertThat(respuesta.intencion()).isEqualTo("GENERAR_PLAN");
        assertThat(respuesta.generadoConIA()).isTrue();
        assertThat(respuesta.tipoMensaje()).isEqualTo("PLAN_SUGERIDO");
        assertThat(respuesta.propuestaPlan().actividades()).hasSize(3);
        // el texto junta lo que dijo la IA con el detalle calculado por el sistema
        assertThat(respuesta.respuesta()).startsWith("Dale, te armo una propuesta.")
            .contains("3 sesiones").contains("26 oct al 30 oct").contains("2,4 h por día").contains("Algebra, Fisica").contains("motor");
        assertThat(codigos(respuesta)).containsExactly("CONFIRMAR_PLAN", "VER_PLAN");
        assertThat(respuesta.acciones().get(0).datos()).containsEntry("tipo", "APRENDIZAJE");

        ArgumentCaptor<PlanRequest> pedido = ArgumentCaptor.forClass(PlanRequest.class);
        verify(planService).generar(eq(USUARIO), pedido.capture());
        assertThat(pedido.getValue().tipo()).isEqualTo("APRENDIZAJE");
        // el agente NUNCA confirma un plan por su cuenta
        verify(planService, never()).confirmar(any(), any());
        verify(planService, never()).actualizar(any(), any());
    }

    @Test
    void sinTipoDePlanSeUsaElPlanPorExamen() {
        agente.interpretacion = interpretacion(Intencion.GENERAR_PLAN, "Dale.");
        when(planService.generar(eq(USUARIO), any(PlanRequest.class))).thenReturn(propuesta(List.of()));

        servicio.conversar(USUARIO, mensaje("armame el plan"));

        ArgumentCaptor<PlanRequest> pedido = ArgumentCaptor.forClass(PlanRequest.class);
        verify(planService).generar(eq(USUARIO), pedido.capture());
        assertThat(pedido.getValue().tipo()).isEqualTo("POR_EXAMEN");
    }

    @Test
    void siNoAlcanzaElTiempoLaRespuestaAvisaLaSobrecarga() {
        agente.interpretacion = interpretacion(Intencion.GENERAR_PLAN, "Dale.");
        when(planService.generar(eq(USUARIO), any(PlanRequest.class)))
            .thenReturn(propuesta(List.of(new SobrecargaResponse(101, "Parcial de Fisica", 150))));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("armame el plan"));

        assertThat(respuesta.respuesta()).contains("Ojo").contains("Parcial de Fisica").contains("2 h 30 min");
    }

    @Test
    void siFaltaInformacionParaElPlanSeExplicaQueCargar() {
        agente.interpretacion = interpretacion(Intencion.GENERAR_PLAN, "Dale.");
        when(planService.generar(eq(USUARIO), any(PlanRequest.class)))
            .thenThrow(new InformacionInsuficienteException("No tenes materias en curso."));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("armame el plan"));

        assertThat(respuesta.respuesta()).contains("No tenes materias en curso.");
        assertThat(respuesta.propuestaPlan()).isNull();
        assertThat(respuesta.acciones()).isEmpty();
    }

    // ---- REPLANIFICAR --------------------------------------------------------------------

    @Test
    void replanificarMuestraLosCambiosSinAplicarlos() {
        agente.interpretacion = interpretacion(Intencion.REPLANIFICAR, "Recalculo tu plan.");
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(2, 3));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("reorganizá mi plan"));

        assertThat(respuesta.replanificacion().planId()).isEqualTo(7);
        assertThat(respuesta.respuesta()).contains("se quitan 3 sesiones y se agregan 2").contains("5 quedan igual");
        assertThat(codigos(respuesta)).containsExactly("CONFIRMAR_CAMBIOS", "VER_PLAN");
        assertThat(respuesta.acciones().get(0).datos()).containsEntry("planId", 7);
        verify(planService, never()).actualizar(any(), any());
    }

    @Test
    void siElPlanYaSeAjustaNoPideCambiarNada() {
        agente.interpretacion = interpretacion(Intencion.REPLANIFICAR, "Reviso.");
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(0, 0));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("recalculá"));

        assertThat(respuesta.respuesta()).contains("no hace falta cambiar nada");
        assertThat(codigos(respuesta)).containsExactly("VER_PLAN"); // no hay cambios para confirmar
    }

    @Test
    void replanificarSinPlanActivoArmaUnaPropuestaNueva() {
        agente.interpretacion = interpretacion(Intencion.REPLANIFICAR, "Recalculo.");
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenThrow(new PlanNoEncontradoException());
        when(planService.generar(eq(USUARIO), any(PlanRequest.class))).thenReturn(propuesta(List.of()));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("reorganizá mi plan"));

        assertThat(respuesta.respuesta()).startsWith("Todavía no tenés un plan activo").contains("3 sesiones");
        assertThat(respuesta.propuestaPlan()).isNotNull();
    }

    // ---- BLOQUEAR_DIA y AGREGAR_TIEMPO -------------------------------------------------------

    @Test
    void bloquearUnDiaCompletoGuardaLaExcepcionYProponeComoQuedaElPlan() {
        agente.interpretacion = new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.", null, LocalDate.of(2026, 10, 27), null, null);
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any(ExcepcionDisponibilidadRequest.class))).thenReturn(bloque(55, false));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(2, 2));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el martes no puedo"));

        ArgumentCaptor<ExcepcionDisponibilidadRequest> pedido = ArgumentCaptor.forClass(ExcepcionDisponibilidadRequest.class);
        verify(disponibilidadService).agregarExcepcion(eq(USUARIO), pedido.capture());
        assertThat(pedido.getValue().fecha()).isEqualTo(LocalDate.of(2026, 10, 27));
        assertThat(pedido.getValue().horaInicio()).isEqualTo(LocalTime.of(0, 0));
        assertThat(pedido.getValue().horaFin()).isEqualTo(LocalTime.of(23, 59));
        assertThat(pedido.getValue().esDisponible()).isFalse();
        // se informa exactamente lo que se hizo, se propone el plan y se ofrece deshacer
        assertThat(respuesta.respuesta()).contains("Bloqueé el 27 oct.").contains("se quitan 2 sesiones");
        assertThat(codigos(respuesta)).containsExactly("CONFIRMAR_CAMBIOS", "VER_PLAN", "DESHACER_EXCEPCION");
        assertThat(respuesta.acciones().get(2).datos()).containsEntry("bloqueId", 55);
        verify(planService, never()).actualizar(any(), any());
    }

    @Test
    void bloquearUnaParteDelDiaUsaEsasHoras() {
        agente.interpretacion = new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.", null, LocalDate.of(2026, 10, 29),
            LocalTime.of(13, 0), LocalTime.of(20, 0));
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any(ExcepcionDisponibilidadRequest.class))).thenReturn(bloque(56, false));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(1, 1));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el jueves a la tarde no puedo"));

        assertThat(respuesta.respuesta()).contains("Bloqueé el 29 oct, de 13:00 a 20:00.");
    }

    @Test
    void agregarTiempoExtraGuardaUnBloqueDisponible() {
        agente.interpretacion = new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto.", null, LocalDate.of(2026, 10, 31),
            LocalTime.of(10, 0), LocalTime.of(14, 0));
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any(ExcepcionDisponibilidadRequest.class))).thenReturn(bloque(57, true));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(1, 0));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el sábado tengo libre de 10 a 14"));

        ArgumentCaptor<ExcepcionDisponibilidadRequest> pedido = ArgumentCaptor.forClass(ExcepcionDisponibilidadRequest.class);
        verify(disponibilidadService).agregarExcepcion(eq(USUARIO), pedido.capture());
        assertThat(pedido.getValue().esDisponible()).isTrue();
        assertThat(respuesta.respuesta()).contains("Anoté tiempo extra el 31 oct, de 10:00 a 14:00.");
    }

    @Test
    void sinHorasNoSeInventaElTiempoExtra() {
        agente.interpretacion = new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto.", null, LocalDate.of(2026, 10, 31), null, null);

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el sábado tengo tiempo"));

        assertThat(respuesta.respuesta()).contains("Entre qué horas");
        verifyNoInteractions(disponibilidadService);
    }

    @Test
    void sinFechaSePreguntaYNoSeGuardaNada() {
        agente.interpretacion = interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.");

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("no puedo"));

        assertThat(respuesta.respuesta()).contains("para qué día");
        verifyNoInteractions(disponibilidadService);
    }

    @Test
    void unaFechaPasadaSeRechaza() {
        agente.interpretacion = new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.", null, LocalDate.of(2026, 10, 20), null, null);

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el martes pasado no pude"));

        assertThat(respuesta.respuesta()).contains("ya pasó");
        verifyNoInteractions(disponibilidadService);
    }

    // La validacion de las horas (incluido el cruce de la medianoche) es de DisponibilidadService: el chat
    // solo le pasa el pedido y, si la rechaza, le cuenta el motivo al estudiante.
    @Test
    void siLasHorasNoSonValidasElChatCuentaElMotivo() {
        agente.interpretacion = new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto.", null, LocalDate.of(2026, 10, 31),
            LocalTime.of(14, 0), LocalTime.of(10, 0));
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any()))
            .thenThrow(new HoraInvalidaException("La hora de fin debe ser posterior a la hora de inicio"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el sábado de 14 a 10"));

        assertThat(respuesta.respuesta()).contains("posterior");
    }

    @Test
    void unaHoraDeFinALasCeroHorasSePasaAlServicioQueLaTomaComoFinDelDia() {
        agente.interpretacion = new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto.", null, LocalDate.of(2026, 10, 31),
            LocalTime.of(22, 0), LocalTime.of(0, 0));
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any()))
            .thenReturn(bloque(5, true));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(1, 0));

        servicio.conversar(USUARIO, mensaje("el sábado de 22 a medianoche"));

        ArgumentCaptor<ExcepcionDisponibilidadRequest> pedido = ArgumentCaptor.forClass(ExcepcionDisponibilidadRequest.class);
        verify(disponibilidadService).agregarExcepcion(eq(USUARIO), pedido.capture());
        assertThat(pedido.getValue().horaFin()).isEqualTo(LocalTime.of(0, 0));
    }

    @Test
    void siYaHayUnBloqueQueSeSuperponeSeAvisaYNoSeReplanifica() {
        agente.interpretacion = new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.", null, LocalDate.of(2026, 10, 27), null, null);
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any(ExcepcionDisponibilidadRequest.class))).thenThrow(new SuperposicionBloqueException());

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el martes no puedo"));

        assertThat(respuesta.respuesta()).contains("se superpone");
        verifyNoInteractions(planService);
    }

    @Test
    void bloquearUnDiaSinPlanActivoSoloGuardaLaExcepcionYOfreceDeshacer() {
        agente.interpretacion = new Interpretacion(Intencion.BLOQUEAR_DIA, "Entendido.", null, LocalDate.of(2026, 10, 27), null, null);
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any(ExcepcionDisponibilidadRequest.class))).thenReturn(bloque(58, false));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenThrow(new PlanNoEncontradoException());

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("el martes no puedo"));

        assertThat(respuesta.respuesta()).contains("Bloqueé el 27 oct.").contains("Todavía no tenés un plan activo");
        assertThat(codigos(respuesta)).containsExactly("DESHACER_EXCEPCION");
    }

    // ---- RESUMEN ------------------------------------------------------------------------------

    @Test
    void pedirUnResumenDevuelveElTextoDeLaIA() {
        agente.interpretacion = interpretacion(Intencion.RESUMEN, "Dale.");
        when(resumenService.generar(USUARIO, null, null)).thenReturn(new ResumenResponse("Venís bien.", true, false, null, null));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("cómo vengo"));

        assertThat(respuesta.respuesta()).isEqualTo("Venís bien.");
        assertThat(respuesta.tipoMensaje()).isEqualTo("RESUMEN");
        assertThat(respuesta.generadoConIA()).isTrue();
    }

    @Test
    void siElResumenFallaSeOfreceElDashboard() {
        agente.interpretacion = interpretacion(Intencion.RESUMEN, "Dale.");
        when(resumenService.generar(USUARIO, null, null))
            .thenReturn(new ResumenResponse(null, false, false, "No pude generar el resumen con el asistente de IA.", null));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("cómo vengo"));

        assertThat(respuesta.respuesta()).contains("No pude generar el resumen");
        assertThat(respuesta.generadoConIA()).isFalse();
        assertThat(codigos(respuesta)).containsExactly("IR_DASHBOARD");
    }

    // ---- alcance del agente ------------------------------------------------------------------

    @Test
    void unaRecetaNoSeResponde() {
        agente.interpretacion = interpretacion(Intencion.FUERA_DE_ALCANCE, "Mezclá harina, manteca y dulce de membrillo...");

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("decime la receta de la pasta frola"));

        assertThat(respuesta.respuesta()).startsWith("No puedo responder a esa consulta").doesNotContain("harina");
        assertThat(respuesta.intencion()).isEqualTo("FUERA_DE_ALCANCE");
    }

    @Test
    void unaConsultaDeContenidoSeRechazaConUnaRespuestaFijaYNoSeEjecutaNada() {
        // aunque la IA "quisiera" contestar el tema, la respuesta al estudiante es la de alcance
        agente.interpretacion = interpretacion(Intencion.FUERA_DE_ALCANCE, "La derivada de x² es 2x, porque...");

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("explicame derivadas"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_FUERA_DE_ALCANCE);
        assertThat(respuesta.respuesta()).contains("no actúo como tutor").contains("planificación");
        assertThat(respuesta.respuesta()).contains("No puedo responder a esa consulta");
        assertThat(respuesta.respuesta()).doesNotContain("2x");
        verifyNoInteractions(planService, disponibilidadService, resumenService);
    }

    @Test
    void lasConsultasYLaCharlaSeRespondenConElTextoDeLaIA() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR, "Tu próximo parcial es el 2/11.");

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("cuándo es mi parcial"));

        assertThat(respuesta.respuesta()).isEqualTo("Tu próximo parcial es el 2/11.");
        assertThat(respuesta.intencion()).isEqualTo("CONSULTAR");
        verifyNoInteractions(planService, disponibilidadService);
    }

    @Test
    void siLaIAContestaVacioHayUnTextoPorDefecto() {
        agente.interpretacion = interpretacion(Intencion.CONVERSAR, "");

        assertThat(servicio.conversar(USUARIO, mensaje("hola")).respuesta()).contains("Contame qué necesitás");
    }

    // ---- fallback (E1) ---------------------------------------------------------------------------

    @Test
    void siLaIAFallaSeInformaYSeOfreceElPlanificadorAutomatico() {
        agente.caido = true;

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("armame un plan"));

        assertThat(respuesta.generadoConIA()).isFalse();
        assertThat(respuesta.intencion()).isEqualTo("NO_DISPONIBLE");
        assertThat(respuesta.respuesta()).contains("planificador automático");
        assertThat(codigos(respuesta)).containsExactly("IR_PLAN");
        verifyNoInteractions(planService, disponibilidadService); // no se modifica ningun plan
    }

    @Test
    void elDetalleDeLaFallaNoLlegaAlEstudiante() {
        agente.caido = true;

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("hola"));

        assertThat(respuesta.respuesta()).doesNotContain("API caida").doesNotContain("simulada");
    }

    // ---- historial -------------------------------------------------------------------------------

    @Test
    void laConversacionQuedaGuardadaConElMensajeYLaRespuesta() {
        agente.interpretacion = interpretacion(Intencion.CONVERSAR, "Hola, ¿en qué te ayudo?");

        servicio.conversar(USUARIO, mensaje("  hola  "));

        ArgumentCaptor<ConversacionAgente> guardada = ArgumentCaptor.forClass(ConversacionAgente.class);
        verify(conversaciones).save(guardada.capture());
        List<MensajeConversacion> mensajes = guardada.getValue().getMensajes();
        assertThat(mensajes).hasSize(2);
        assertThat(mensajes.get(0).getRol()).isEqualTo("USUARIO");
        assertThat(mensajes.get(0).getContenido()).isEqualTo("hola");
        assertThat(mensajes.get(1).getRol()).isEqualTo("AGENTE");
        assertThat(mensajes.get(1).getTipo()).isEqualTo("TEXTO");
        assertThat(guardada.getValue().getUsuarioId()).isEqualTo(USUARIO);
        assertThat(guardada.getValue().getTipoAgente()).isEqualTo("PLANIFICADOR");
    }

    @Test
    void lasPropuestasDePlanSeGuardanComoPlanSugerido() {
        agente.interpretacion = interpretacion(Intencion.GENERAR_PLAN, "Dale.");
        when(planService.generar(eq(USUARIO), any(PlanRequest.class))).thenReturn(propuesta(List.of()));

        servicio.conversar(USUARIO, mensaje("armame el plan"));

        ArgumentCaptor<ConversacionAgente> guardada = ArgumentCaptor.forClass(ConversacionAgente.class);
        verify(conversaciones).save(guardada.capture());
        assertThat(guardada.getValue().getMensajes().get(1).getTipo()).isEqualTo("PLAN_SUGERIDO");
    }

    @Test
    void tambienSeGuardaLaConversacionCuandoLaIAFalla() {
        agente.caido = true;

        servicio.conversar(USUARIO, mensaje("hola"));

        ArgumentCaptor<ConversacionAgente> guardada = ArgumentCaptor.forClass(ConversacionAgente.class);
        verify(conversaciones).save(guardada.capture());
        assertThat(guardada.getValue().getMensajes()).hasSize(2);
    }

    @Test
    void laIARecibeLosMensajesAnterioresDeLaConversacion() {
        agente.interpretacion = interpretacion(Intencion.CONVERSAR, "Primera respuesta");
        ConversacionAgente conversacion = new ConversacionAgente(USUARIO, "PLANIFICADOR", LocalDateTime.of(2026, 10, 26, 11, 0));
        when(conversaciones.findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(USUARIO, "PLANIFICADOR"))
            .thenReturn(Optional.of(conversacion));

        servicio.conversar(USUARIO, mensaje("uno"));
        servicio.conversar(USUARIO, mensaje("dos"));

        assertThat(agente.historiales.get(0)).isEmpty();
        assertThat(agente.historiales.get(1)).extracting(m -> m.rol() + ":" + m.contenido())
            .containsExactly("user:uno", "assistant:Primera respuesta");
        assertThat(agente.mensajes).containsExactly("uno", "dos");
    }

    @Test
    void laIARecibeElContextoAcademicoDelUsuarioAutenticado() {
        servicio.conversar(USUARIO, mensaje("hola"));

        verify(contexto).construir(USUARIO);
        assertThat(agente.contextos).containsExactly("{\"hoy\":\"2026-10-26\"}");
    }

    @Test
    void elHistorialSeDevuelveEnHoraLocal() {
        ConversacionAgente conversacion = new ConversacionAgente(USUARIO, "PLANIFICADOR", LocalDateTime.of(2026, 10, 26, 11, 0));
        conversacion.agregar(new MensajeConversacion("USUARIO", "TEXTO", "hola", LocalDateTime.of(2026, 10, 26, 21, 0)));
        conversacion.agregar(new MensajeConversacion("AGENTE", "TEXTO", "¡Hola!", LocalDateTime.of(2026, 10, 26, 21, 0)));
        when(conversaciones.findFirstByUsuarioIdAndTipoAgenteOrderByFechaUltimoMensajeDesc(USUARIO, "PLANIFICADOR"))
            .thenReturn(Optional.of(conversacion));

        List<MensajeHistorialResponse> historial = servicio.historial(USUARIO);

        assertThat(historial).hasSize(2);
        assertThat(historial.get(0).contenido()).isEqualTo("hola");
        assertThat(historial.get(0).fecha()).isEqualTo(LocalDateTime.of(2026, 10, 26, 18, 0)); // 21:00 UTC = 18:00 en Buenos Aires
    }

    @Test
    void sinConversacionElHistorialEstaVacio() {
        assertThat(servicio.historial(USUARIO)).isEmpty();
    }

    @Test
    void borrarElHistorialEliminaLasConversacionesDelUsuario() {
        ConversacionAgente conversacion = new ConversacionAgente(USUARIO, "PLANIFICADOR", LocalDateTime.of(2026, 10, 26, 11, 0));
        when(conversaciones.findByUsuarioId(USUARIO)).thenReturn(List.of(conversacion));

        servicio.borrarHistorial(USUARIO);

        verify(conversaciones).deleteAll(List.of(conversacion));
    }

    @Test
    void unaConversacionNoGuardaMasDeLosUltimosMensajes() {
        ConversacionAgente conversacion = new ConversacionAgente(USUARIO, "PLANIFICADOR", LocalDateTime.of(2026, 10, 26, 11, 0));
        for (int i = 0; i < ConversacionAgente.MAXIMO_MENSAJES + 20; i++) {
            conversacion.agregar(new MensajeConversacion("USUARIO", "TEXTO", "mensaje " + i, LocalDateTime.of(2026, 10, 26, 11, 0)));
        }

        assertThat(conversacion.getMensajes()).hasSize(ConversacionAgente.MAXIMO_MENSAJES);
        assertThat(conversacion.getMensajes().get(0).getContenido()).isEqualTo("mensaje 20"); // se descartan los mas viejos
    }

    // ---- CU-10: el resumen se guarda en el historial -----------------------------------------------------

    @Test
    void elResumenSeGuardaEnElHistorialComoMensajeDeTipoResumen() {
        when(resumenService.generar(USUARIO, null, null)).thenReturn(new ResumenResponse("Venís bien.", true, false, null, null));

        ResumenResponse resumen = servicio.resumen(USUARIO, null, null);

        assertThat(resumen.resumen()).isEqualTo("Venís bien.");
        ArgumentCaptor<ConversacionAgente> guardada = ArgumentCaptor.forClass(ConversacionAgente.class);
        verify(conversaciones).save(guardada.capture());
        assertThat(guardada.getValue().getMensajes()).hasSize(1);
        assertThat(guardada.getValue().getMensajes().get(0).getTipo()).isEqualTo("RESUMEN");
        assertThat(guardada.getValue().getMensajes().get(0).getRol()).isEqualTo("AGENTE");
    }

    @Test
    void siNoHayResumenNoSeGuardaNada() {
        DashboardResponse sinDatos = null;
        when(resumenService.generar(USUARIO, null, null)).thenReturn(new ResumenResponse(null, false, true, "Faltan datos", sinDatos));

        servicio.resumen(USUARIO, null, null);

        verify(conversaciones, never()).save(any());
    }

    @Test
    void siElTiempoExtraNoVaASerUsadoElChatLoAvisa() {
        agente.interpretacion = new Interpretacion(Intencion.AGREGAR_TIEMPO, "Perfecto.", null, LocalDate.of(2026, 10, 31),
            LocalTime.of(0, 4), LocalTime.of(1, 4));
        when(disponibilidadService.agregarExcepcion(eq(USUARIO), any()))
            .thenReturn(new BloqueDisponibilidadResponse(5, false, null, LocalDate.of(2026, 10, 31), LocalTime.of(0, 4), LocalTime.of(1, 4), true,
                "Ese horario empieza dentro de las próximas 2 horas: el plan no lo va a usar."));
        when(planService.proponerReplanificacion(eq(USUARIO), any(EventoPlanRequest.class))).thenReturn(replanificacion(0, 0));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("hoy tengo libre de 00:04 a 01:04"));

        assertThat(respuesta.respuesta()).contains("el plan no lo va a usar");
    }

    // ---- CONSULTAR_MATERIAL (RAG) ------------------------------------------------------------

    private FragmentoEncontrado fragmento(String materialId, String titulo, String texto) {
        return new FragmentoEncontrado(materialId, titulo, 5, null, 0, texto, 0.7);
    }

    private void hayFragmentos(FragmentoEncontrado... fragmentos) {
        when(recuperador.buscar(eq(USUARIO), any(), any())).thenReturn(List.of(fragmentos));
    }

    @Test
    void unaConsultaDelMaterialSeResponderConLosFragmentosYCitaLaFuente() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        hayFragmentos(fragmento("m1", "Apunte derivadas", "La derivada mide la tasa de cambio instantanea."));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("explicame que es una derivada"));

        assertThat(respuesta.intencion()).isEqualTo("CONSULTAR_MATERIAL");
        assertThat(respuesta.generadoConIA()).isTrue();
        assertThat(respuesta.respuesta()).isEqualTo("La derivada mide la tasa de cambio.\n\nFuente: Apunte derivadas");
        assertThat(respuesta.fuentes()).containsExactly(new FuenteMaterial("m1", "Apunte derivadas"));
        // a la IA solo le llegan la pregunta y los fragmentos encontrados
        assertThat(agente.preguntasDeMaterial).containsExactly("explicame que es una derivada");
        assertThat(agente.fragmentosEnviados.get(0)).hasSize(1);
        assertThat(agente.fragmentosEnviados.get(0).get(0).titulo()).isEqualTo("Apunte derivadas");
        assertThat(agente.fragmentosEnviados.get(0).get(0).texto()).contains("tasa de cambio");
        verifyNoInteractions(planService, disponibilidadService, resumenService);
    }

    @Test
    void laBusquedaSeHaceSoloEnElMaterialDelUsuarioAutenticado() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        hayFragmentos(fragmento("m1", "Apunte", "texto"));

        servicio.conversar(USUARIO, mensaje("que es una derivada"));

        verify(recuperador).buscar(USUARIO, null, "que es una derivada");
    }

    @Test
    void soloSeCitanLasFuentesQueLaIAUsoYNoSeRepiteElMismoMaterial() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        agente.respuestaMaterial = new RespuestaMaterial(true, "Respuesta.", List.of(0, 2));
        hayFragmentos(fragmento("m1", "Apunte A", "uno"), fragmento("m2", "Apunte B", "dos"), fragmento("m1", "Apunte A", "tres"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("pregunta"));

        // usó los fragmentos 0 y 2, que son del mismo material: una sola fuente; el de Apunte B no se cita
        assertThat(respuesta.fuentes()).containsExactly(new FuenteMaterial("m1", "Apunte A"));
        assertThat(respuesta.respuesta()).endsWith("Fuente: Apunte A");
    }

    @Test
    void conVariasFuentesSeListanTodasEnOrden() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        agente.respuestaMaterial = new RespuestaMaterial(true, "Respuesta.", List.of(0, 1));
        hayFragmentos(fragmento("m1", "Apunte A", "uno"), fragmento("m2", "Apunte B", "dos"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("pregunta"));

        assertThat(respuesta.respuesta()).endsWith("Fuentes: Apunte A, Apunte B");
        assertThat(respuesta.fuentes()).extracting(FuenteMaterial::titulo).containsExactly("Apunte A", "Apunte B");
    }

    @Test
    void siLaIANoIndicaFuentesValidasSeCitanLosMaterialesQueSeLeDieron() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        agente.respuestaMaterial = new RespuestaMaterial(true, "Respuesta.", List.of());
        hayFragmentos(fragmento("m1", "Apunte A", "uno"), fragmento("m2", "Apunte B", "dos"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("pregunta"));

        assertThat(respuesta.fuentes()).extracting(FuenteMaterial::titulo).containsExactly("Apunte A", "Apunte B");
    }

    @Test
    void sinFragmentosParecidosNoSeLlamaALaIAYSeDiceQueNoEstaEnElMaterial() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        hayFragmentos();

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("explicame la fotosintesis"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_SIN_RESULTADOS_MATERIAL);
        assertThat(respuesta.respuesta()).contains("No encuentro eso en tu material");
        assertThat(respuesta.fuentes()).isEmpty();
        assertThat(respuesta.generadoConIA()).isTrue();
        assertThat(agente.preguntasDeMaterial).isEmpty(); // ni siquiera se le pregunta a la IA
    }

    @Test
    void unaRecetaMalClasificadaComoConsultaDeMaterialIgualNoSeResponde() {
        // segunda barrera: aunque la IA se equivoque de intencion, sin fragmentos del material no hay respuesta
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "Mezclá harina, manteca y dulce de membrillo.");
        hayFragmentos();

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("decime la receta de la pasta frola"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_SIN_RESULTADOS_MATERIAL).doesNotContain("harina");
    }

    @Test
    void siLosFragmentosNoContestanLaPreguntaLaIAPuedeNegarseYSeDiceQueNoEstaEnElMaterial() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        agente.respuestaMaterial = new RespuestaMaterial(false, "Inventé algo", List.of(0));
        hayFragmentos(fragmento("m1", "Apunte A", "texto de otro tema"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("pregunta"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_SIN_RESULTADOS_MATERIAL).doesNotContain("Inventé");
        assertThat(respuesta.fuentes()).isEmpty();
    }

    @Test
    void conElCorpusVacioSeExplicaComoAgregarMaterialYNoSeBuscaNiSeLlamaALaIA() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        when(recuperador.corpusVacio(USUARIO)).thenReturn(true);

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("explicame que es una derivada"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_CORPUS_VACIO);
        assertThat(respuesta.respuesta()).contains("biblioteca del asistente").contains("Material").contains("Agregar a la biblioteca");
        assertThat(respuesta.intencion()).isEqualTo("CONSULTAR_MATERIAL");
        assertThat(respuesta.generadoConIA()).isTrue();
        assertThat(respuesta.fuentes()).isEmpty();
        assertThat(respuesta.acciones()).extracting(AccionSugerida::codigo).containsExactly("IR_MATERIAL");
        assertThat(agente.preguntasDeMaterial).isEmpty();
        verify(recuperador, never()).buscar(any(), any(), any());
    }

    @Test
    void conCorpusPeroSinNadaRelevanteSeMantieneElTextoNoEncuentroEso() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        when(recuperador.corpusVacio(USUARIO)).thenReturn(false);
        hayFragmentos();

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("explicame la fotosintesis"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_SIN_RESULTADOS_MATERIAL).startsWith("No encuentro eso en tu material");
        assertThat(respuesta.acciones()).isEmpty();
    }

    @Test
    void siElCorpusNoRespondeSeAvisaYElChatSigueFuncionando() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        when(recuperador.corpusVacio(any())).thenThrow(new CorpusNoDisponibleException("Qdrant caido"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("que es una derivada"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_MATERIAL_NO_DISPONIBLE);
        assertThat(respuesta.generadoConIA()).isFalse();
        assertThat(respuesta.fuentes()).isEmpty();
    }

    @Test
    void siFallanLosEmbeddingsSeAvisaQueNoSePuedeBuscarEnElMaterial() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        when(recuperador.buscar(any(), any(), any())).thenThrow(new EmbeddingsNoDisponibleException("sin conexion"));

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("que es una derivada"));

        assertThat(respuesta.respuesta()).isEqualTo(AgenteService.MENSAJE_MATERIAL_NO_DISPONIBLE);
        assertThat(respuesta.generadoConIA()).isFalse();
        assertThat(respuesta.intencion()).isEqualTo("CONSULTAR_MATERIAL");
        assertThat(respuesta.fuentes()).isEmpty();
    }

    @Test
    void siLaIAFallaAlRedactarLaRespuestaSeUsaElFallbackDeSiempre() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        hayFragmentos(fragmento("m1", "Apunte A", "texto"));
        agente.caidoAlResponderMaterial = true;

        RespuestaChat respuesta = servicio.conversar(USUARIO, mensaje("que es una derivada"));

        assertThat(respuesta.intencion()).isEqualTo("NO_DISPONIBLE");
        assertThat(respuesta.generadoConIA()).isFalse();
    }

    @Test
    void laRespuestaConSusFuentesQuedaEnElHistorial() {
        agente.interpretacion = interpretacion(Intencion.CONSULTAR_MATERIAL, "");
        hayFragmentos(fragmento("m1", "Apunte derivadas", "texto"));

        servicio.conversar(USUARIO, mensaje("que es una derivada"));

        ArgumentCaptor<ConversacionAgente> guardada = ArgumentCaptor.forClass(ConversacionAgente.class);
        verify(conversaciones).save(guardada.capture());
        List<MensajeConversacion> mensajes = guardada.getValue().getMensajes();
        assertThat(mensajes.get(1).getContenido()).endsWith("Fuente: Apunte derivadas");
    }
}
